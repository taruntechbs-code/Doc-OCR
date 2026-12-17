#!/usr/bin/env python3
"""
Phase 2 Offline Tamil+English OCR Benchmark across all 23 documents / 30 pages.

Uses `tesserocr` (Tesseract 5.5.4 LSTM) with `tam+eng` `tessdata_fast` stored at
`android-ocr-app/app/src/main/assets/tessdata/`.
Evaluates raw vs preprocessed images (mirroring `ImagePreprocessorCore`) and computes:
- latency (ms per page)
- Tamil / Latin / digit / noise character ratios
- mean & median word confidence (0.0..1.0)
- read-only key-anchor recall against `ground_truth.json`
- candidate VLM fallback escalation triggers

Writes `docs/phase2_ocr_benchmark.json` and raw OCR text dumps to `docs/phase2_ocr_samples/`.
"""

from __future__ import annotations

import hashlib
import json
import re
import statistics
import time
from pathlib import Path
from typing import Any

import cv2
import numpy as np
import pymupdf
import tesserocr
from PIL import Image

ROOT_DIR = Path(__file__).resolve().parent.parent
BUNDLES_DIR = ROOT_DIR / "dataset" / "khacks_dataset-feat-ps1-entangled-realism" / "data" / "bundles"
TESSDATA_DIR = ROOT_DIR / "android-ocr-app" / "app" / "src" / "main" / "assets" / "tessdata"
OUTPUT_JSON = ROOT_DIR / "docs" / "phase2_ocr_benchmark.json"
SAMPLES_DIR = ROOT_DIR / "docs" / "phase2_ocr_samples"

TARGET_BUNDLES = [
    "bundle_a_unpartitioned_estate",
    "bundle_b_boundary_drift",
    "bundle_c_clean_control",
    "bundle_d_heavily_entangled_estate",
]


def doc_type_to_hint(doc_type: str) -> str:
    dt = doc_type.upper()
    if "FMB" in dt:
        return "FMB_SKETCH"
    if any(k in dt for k in ("ADANGAL", "KOORCHIT", "MEMO")):
        return "HANDWRITTEN_NOTE"
    return "PRINTED_FORM_OR_DEED"


def cap_max_side(gray: np.ndarray, max_side: int = 2400) -> np.ndarray:
    h, w = gray.shape[:2]
    m = max(h, w)
    if m <= max_side:
        return gray
    scale = max_side / float(m)
    new_w = max(1, int(round(w * scale)))
    new_h = max(1, int(round(h * scale)))
    interp = cv2.INTER_AREA if scale < 0.75 else cv2.INTER_LINEAR
    return cv2.resize(gray, (new_w, new_h), interpolation=interp)


def flatten_shadows(gray: np.ndarray, grid_cells: int = 16) -> np.ndarray:
    h, w = gray.shape
    gx = min(grid_cells, max(2, w // 8))
    gy = min(grid_cells, max(2, h // 8))
    bg_grid = np.zeros((gy, gx), dtype=np.float32)
    for cy in range(gy):
        y0 = cy * h // gy
        y1 = max(y0 + 1, (cy + 1) * h // gy)
        for cx in range(gx):
            x0 = cx * w // gx
            x1 = max(x0 + 1, (cx + 1) * w // gx)
            bg_grid[cy, cx] = max(32.0, float(np.percentile(gray[y0:y1, x0:x1], 90)))
    smooth = cv2.blur(bg_grid, (3, 3))
    bg_full = cv2.resize(smooth, (w, h), interpolation=cv2.INTER_LINEAR)
    norm = np.clip(gray.astype(np.float32) * 235.0 / np.maximum(bg_full, 32.0), 0, 255)
    return norm.astype(np.uint8)


def preprocess_for_ocr(rgb: np.ndarray, hint: str) -> tuple[Image.Image, dict[str, Any]]:
    gray = cv2.cvtColor(rgb, cv2.COLOR_RGB2GRAY)
    gray = cap_max_side(gray, 2400)

    lap_var = float(cv2.Laplacian(gray, cv2.CV_64F).var())
    p5, p50, p95 = [float(x) for x in np.percentile(gray, [5, 50, 95])]
    spread = p95 - p5

    # Smooth paper illumination normalization preserving 8-bit grayscale anti-aliased Tamil diacritics
    # (Tesseract 5 LSTM runs Leptonica adaptive Otsu internally; hard pre-binarization degrades faded scans).
    flat = flatten_shadows(gray)
    if hint == "PRINTED_FORM_OR_DEED":
        if spread < 65.0:
            lo, hi = np.percentile(flat, [1.0, 97.0])
            out = (
                np.clip((flat.astype(np.float32) - lo) * 255.0 / max(1.0, hi - lo), 0, 255).astype(np.uint8)
                if (hi - lo) > 4
                else flat
            )
        else:
            out = flat
    elif hint == "HANDWRITTEN_NOTE":
        clahe = cv2.createCLAHE(clipLimit=1.6, tileGridSize=(8, 8)).apply(flat)
        lo, hi = np.percentile(clahe, [1.0, 97.0])
        out = (
            np.clip((clahe.astype(np.float32) - lo) * 255.0 / max(1.0, hi - lo), 0, 255).astype(np.uint8)
            if (hi - lo) > 4
            else clahe
        )
    else:  # FMB_SKETCH: preserve thin 1-2 px boundary lines & dashed subdivisions in grayscale
        clahe = cv2.createCLAHE(clipLimit=1.8, tileGridSize=(8, 8)).apply(flat)
        lo, hi = np.percentile(clahe, [0.5, 96.0])
        out = (
            np.clip((clahe.astype(np.float32) - lo) * 255.0 / max(1.0, hi - lo), 0, 255).astype(np.uint8)
            if (hi - lo) > 4
            else clahe
        )

    pil_img = Image.fromarray(out).convert("RGB")
    q_info = {
        "laplacian_var": round(lap_var, 2),
        "p5": round(p5, 1),
        "p50": round(p50, 1),
        "p95": round(p95, 1),
        "contrast_spread": round(spread, 1),
    }
    return pil_img, q_info


def classify_script(text: str) -> dict[str, Any]:
    tamil = 0
    latin = 0
    digits = 0
    punct = 0
    noise = 0
    common_punct = set(".,-/:;()'\"%&@#+=*[]{}!?_\\")

    for ch in text:
        if ch.isspace():
            continue
        code = ord(ch)
        if 0x0B80 <= code <= 0x0BFF:
            tamil += 1
        elif ("A" <= ch <= "Z") or ("a" <= ch <= "z"):
            latin += 1
        elif "0" <= ch <= "9":
            digits += 1
        elif ch in common_punct:
            punct += 1
        else:
            noise += 1

    non_ws = max(1, tamil + latin + digits + punct + noise)
    alpha_total = tamil + latin
    tamil_ratio = tamil / non_ws
    latin_ratio = latin / non_ws
    digit_ratio = digits / non_ws
    noise_ratio = noise / non_ws

    if alpha_total == 0:
        label = "UNKNOWN"
    else:
        ta_alpha_frac = tamil / alpha_total
        la_alpha_frac = latin / alpha_total
        if ta_alpha_frac >= 0.75:
            label = "TAMIL"
        elif la_alpha_frac >= 0.75:
            label = "LATIN"
        elif ta_alpha_frac >= 0.10 and la_alpha_frac >= 0.10:
            label = "MIXED_TAMIL_LATIN"
        elif ta_alpha_frac > la_alpha_frac:
            label = "TAMIL"
        else:
            label = "LATIN"

    return {
        "script_detected": label,
        "non_ws_chars": tamil + latin + digits + punct + noise,
        "tamil_chars": tamil,
        "latin_chars": latin,
        "digit_chars": digits,
        "noise_chars": noise,
        "tamil_ratio": round(tamil_ratio, 4),
        "latin_ratio": round(latin_ratio, 4),
        "digit_ratio": round(digit_ratio, 4),
        "noise_ratio": round(noise_ratio, 4),
    }


def extract_anchors_for_doc(gt: dict[str, Any], doc_meta: dict[str, Any]) -> list[str]:
    """Build deterministic, read-only key anchors from ground_truth.json for evaluation."""
    anchors: list[str] = []
    claims = doc_meta.get("key_claims", {})
    doc_type = doc_meta.get("doc_type", "")

    def add_anchor(val: Any) -> None:
        if val is None or isinstance(val, bool):
            return
        if isinstance(val, (int, float)):
            if isinstance(val, float):
                anchors.append(f"{val:.2f}".rstrip("0").rstrip(".") if val * 100 % 10 != 0 else f"{val:.2f}")
                anchors.append(str(val))
            else:
                anchors.append(str(val))
            return
        s = str(val).strip()
        if not s or s.lower() in ("ta_only",):
            return
        # Extract meaningful tokens for compound descriptions
        if "(" in s and ")" in s:
            for part in re.findall(r"\b\d+/\d+[A-Za-z0-9]*\b|\b[A-Za-z]{4,}\b", s):
                anchors.append(part)
        else:
            anchors.append(s)

    for k, v in claims.items():
        if k in ("registered", "mutated", "clean_ec", "partition_deed_found", "old_survey_correlation_present",
                 "only_photocopy_produced", "varisu_cert_missing", "active_mortgages", "heirs_signed",
                 "legal_heirs_total", "absent_heirs", "proposed_sellers_count", "language"):
            continue
        if isinstance(v, list):
            for item in v:
                add_anchor(item)
        elif k in ("vendee", "pattadar", "buyer", "absent_heir_omitted", "rival_claimant", "lender", "mortgagee"):
            # Use distinctive name token (last word >= 4 chars) so initials spacing doesn't break recall
            tokens = [t for t in re.split(r"[\s.]+", str(v)) if len(t) >= 4]
            if tokens:
                anchors.append(tokens[-1])
        elif k in ("owner_death_date", "death_date"):
            # Year is a reliable anchor across DD-MM-YYYY vs YYYY-MM-DD formats
            year_m = re.search(r"\b(19|20)\d{2}\b", str(v))
            if year_m:
                anchors.append(year_m.group(0))
        elif k in ("cash_inr", "principal_inr"):
            # Match either raw digits or Indian/Western comma forms (e.g. 900000 or 9,00,000)
            anchors.append(str(v))
        elif k == "kist_inr" or k == "annual_kist_inr" or k == "unpaid_kist_inr":
            anchors.append(str(int(float(v))))
        elif k == "extent_hectares":
            # In TN Patta/FMB, 0.538 ha often prints as 0.53.8 or 0.538 or 0.54
            anchors.append(str(v))
        elif k == "extent_acres":
            anchors.append(f"{float(v):.2f}" if str(v).endswith("0") or len(str(v).split(".")[1]) == 2 else str(v))
        else:
            add_anchor(v)

    # Add village / taluk jurisdiction check for Deeds, Pattas, ECs, Adangals
    jur = gt.get("jurisdiction", {})
    if jur.get("village") and doc_type in ("SALE_DEED", "PATTA_CHITTA", "ENCUMBRANCE_CERTIFICATE", "VAO_ADANGAL"):
        anchors.append(jur["village"])

    # Deduplicate preserving order
    seen = set()
    unique: list[str] = []
    for a in anchors:
        norm = a.strip()
        if norm and norm.lower() not in seen:
            seen.add(norm.lower())
            unique.append(norm)
    return unique


def normalize_for_anchor(text: str) -> str:
    # Remove commas inside numbers and collapse whitespace
    no_commas = re.sub(r"(?<=\d),(?=\d)", "", text)
    return re.sub(r"\s+", " ", no_commas).lower()


def check_anchor_match(anchor: str, normalized_text: str) -> bool:
    a = anchor.lower().strip()
    if a in normalized_text:
        return True
    # Also check number with trailing .0 stripped or TN hectare dot format (0.538 -> 0.53.8)
    if re.fullmatch(r"0\.\d{3}", a):
        tn_ha = f"{a[:4]}.{a[4]}"
        if tn_ha in normalized_text:
            return True
    if re.fullmatch(r"\d+\.\d+0", a):
        if a.rstrip("0").rstrip(".") in normalized_text:
            return True
    # Strip spaces around slash in survey/doc numbers
    compact_text = re.sub(r"\s*/\s*", "/", normalized_text)
    if a in compact_text:
        return True
    return False


def evaluate_vlm_gate(
    hint: str,
    avg_conf: float,
    script_info: dict[str, Any],
    q_info: dict[str, Any],
) -> tuple[bool, list[str]]:
    reasons: list[str] = []
    if hint == "HANDWRITTEN_NOTE":
        reasons.append("HINT_HANDWRITTEN_NOTE")
    if hint == "FMB_SKETCH":
        reasons.append("HINT_FMB_SKETCH")
    if avg_conf < 0.78:
        reasons.append(f"LOW_AVG_CONFIDENCE ({avg_conf:.2f} < 0.78)")
    if script_info["non_ws_chars"] < 40:
        reasons.append(f"SPARSE_OCR_TEXT ({script_info['non_ws_chars']} chars < 40)")
    if script_info["noise_ratio"] > 0.12:
        reasons.append(f"HIGH_SYMBOL_NOISE ({script_info['noise_ratio']:.2%})")
    if q_info["laplacian_var"] < 110.0:
        reasons.append(f"BLURRY_INPUT (lapVar={q_info['laplacian_var']:.1f})")
    if q_info["contrast_spread"] < 25.0 and avg_conf < 0.82 and hint != "FMB_SKETCH":
        reasons.append(f"LOW_CONTRAST_LOW_CONF (spread={q_info['contrast_spread']:.1f}, conf={avg_conf:.2f})")
    return (len(reasons) > 0), reasons


def run_ocr_on_image(img: Image.Image, psm: int) -> dict[str, Any]:
    t0 = time.perf_counter()
    with tesserocr.PyTessBaseAPI(
        path=str(TESSDATA_DIR),
        lang="tam+eng",
        oem=tesserocr.OEM.LSTM_ONLY,
        psm=psm,
    ) as api:
        api.SetImage(img)
        text = api.GetUTF8Text()
        confs = [c for c in api.AllWordConfidences() if c >= 0]
    elapsed_ms = int(round((time.perf_counter() - t0) * 1000))
    mean_conf = (sum(confs) / len(confs) / 100.0) if confs else 0.0
    median_conf = (statistics.median(confs) / 100.0) if confs else 0.0
    return {
        "text": text,
        "word_count": len(confs),
        "mean_conf": round(mean_conf, 4),
        "median_conf": round(median_conf, 4),
        "latency_ms": elapsed_ms,
        "script": classify_script(text),
    }


def main() -> None:
    SAMPLES_DIR.mkdir(parents=True, exist_ok=True)
    tess_hashes = {}
    for lang_file in ("tam.traineddata", "eng.traineddata"):
        p = TESSDATA_DIR / lang_file
        data = p.read_bytes()
        tess_hashes[lang_file] = {
            "bytes": len(data),
            "mb": round(len(data) / (1024 * 1024), 2),
            "sha256": hashlib.sha256(data).hexdigest(),
        }

    benchmark: dict[str, Any] = {
        "engine": {
            "selected": "tesserocr / Tesseract LSTM (tam+eng, tessdata_fast)",
            "tesseract_version": tesserocr.tesseract_version().splitlines()[0],
            "tessdata_files": tess_hashes,
            "skipped_candidates": [
                {
                    "name": "monkt/paddleocr-onnx (det.onnx + languages/tamil/rec.onnx + dict.txt)",
                    "reason": (
                        "Verified via HTTP HEAD/GET: detection/v5/det.onnx is 88.0 MB (~84 MiB), "
                        "rec.onnx is 8.97 MB, and languages/tamil/dict.txt contains only 128 tokens "
                        "(incomplete English/punctuation coverage), making it impractical for offline "
                        "bilingual mobile APK size and mixed Tamil+English land record fidelity."
                    ),
                }
            ],
        },
        "documents": [],
    }

    total_pages = 0
    for bundle_name in TARGET_BUNDLES:
        bdir = BUNDLES_DIR / bundle_name
        gt = json.loads((bdir / "ground_truth.json").read_text(encoding="utf-8"))
        bundle_out_dir = SAMPLES_DIR / bundle_name
        bundle_out_dir.mkdir(parents=True, exist_ok=True)

        for doc_meta in gt["documents"]:
            fname = doc_meta["filename"]
            doc_type = doc_meta["doc_type"]
            hint = doc_type_to_hint(doc_type)
            psm = tesserocr.PSM.SPARSE_TEXT if hint == "FMB_SKETCH" else tesserocr.PSM.AUTO
            fpath = bdir / fname

            pages_rgb: list[np.ndarray] = []
            if fname.lower().endswith(".pdf"):
                pdf = pymupdf.open(fpath)
                for page in pdf:
                    pix = page.get_pixmap(dpi=280)
                    arr = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.height, pix.width, pix.n)
                    if pix.n == 4:
                        arr = arr[:, :, :3]
                    pages_rgb.append(arr.copy())
                pdf.close()
            else:
                with Image.open(fpath) as im:
                    pages_rgb.append(np.asarray(im.convert("RGB")))

            raw_pages: list[dict[str, Any]] = []
            prep_pages: list[dict[str, Any]] = []
            raw_texts: list[str] = []
            prep_texts: list[str] = []

            for idx, rgb in enumerate(pages_rgb):
                total_pages += 1
                raw_pil = Image.fromarray(rgb)
                raw_res = run_ocr_on_image(raw_pil, psm=psm)
                prep_pil, q_info = preprocess_for_ocr(rgb, hint=hint)
                prep_res = run_ocr_on_image(prep_pil, psm=psm)

                raw_texts.append(f"--- PAGE {idx + 1} (RAW) ---\n{raw_res['text']}")
                prep_texts.append(f"--- PAGE {idx + 1} (PREPROCESSED: {hint}) ---\n{prep_res['text']}")

                raw_pages.append({k: v for k, v in raw_res.items() if k != "text"} | {"page": idx + 1})
                prep_pages.append(
                    {k: v for k, v in prep_res.items() if k != "text"} | {"page": idx + 1, "quality": q_info}
                )

            combined_raw = "\n".join(raw_texts)
            combined_prep = "\n".join(prep_texts)

            # Save OCR text dumps
            stem = Path(fname).stem
            (bundle_out_dir / f"{stem}_preprocessed.txt").write_text(combined_prep, encoding="utf-8")
            (bundle_out_dir / f"{stem}_raw.txt").write_text(combined_raw, encoding="utf-8")

            anchors = extract_anchors_for_doc(gt, doc_meta)
            norm_raw = normalize_for_anchor(combined_raw)
            norm_prep = normalize_for_anchor(combined_prep)
            raw_hits = [a for a in anchors if check_anchor_match(a, norm_raw)]
            prep_hits = [a for a in anchors if check_anchor_match(a, norm_prep)]

            avg_raw_conf = round(sum(p["mean_conf"] for p in raw_pages) / len(raw_pages), 4)
            avg_prep_conf = round(sum(p["mean_conf"] for p in prep_pages) / len(prep_pages), 4)
            tot_raw_ms = sum(p["latency_ms"] for p in raw_pages)
            tot_prep_ms = sum(p["latency_ms"] for p in prep_pages)
            agg_script = classify_script(combined_prep)
            worst_q = {
                "laplacian_var": min(p["quality"]["laplacian_var"] for p in prep_pages),
                "contrast_spread": min(p["quality"]["contrast_spread"] for p in prep_pages),
            }
            escalate, reasons = evaluate_vlm_gate(hint, avg_prep_conf, agg_script, worst_q)

            benchmark["documents"].append(
                {
                    "bundle": bundle_name,
                    "filename": fname,
                    "doc_type": doc_type,
                    "hint": hint,
                    "page_count": len(pages_rgb),
                    "raw_avg_conf": avg_raw_conf,
                    "preprocessed_avg_conf": avg_prep_conf,
                    "raw_latency_ms": tot_raw_ms,
                    "preprocessed_latency_ms": tot_prep_ms,
                    "script": agg_script,
                    "anchors_checked": anchors,
                    "raw_anchors_matched": raw_hits,
                    "preprocessed_anchors_matched": prep_hits,
                    "raw_recall": f"{len(raw_hits)}/{len(anchors)}",
                    "preprocessed_recall": f"{len(prep_hits)}/{len(anchors)}",
                    "vlm_escalate": escalate,
                    "vlm_reasons": reasons,
                    "pages_raw": raw_pages,
                    "pages_preprocessed": prep_pages,
                }
            )

    benchmark["summary"] = {
        "total_documents": len(benchmark["documents"]),
        "total_pages": total_pages,
        "mean_raw_conf": round(
            sum(d["raw_avg_conf"] for d in benchmark["documents"]) / len(benchmark["documents"]), 4
        ),
        "mean_preprocessed_conf": round(
            sum(d["preprocessed_avg_conf"] for d in benchmark["documents"]) / len(benchmark["documents"]), 4
        ),
        "total_anchors_checked": sum(len(d["anchors_checked"]) for d in benchmark["documents"]),
        "raw_anchors_matched": sum(len(d["raw_anchors_matched"]) for d in benchmark["documents"]),
        "preprocessed_anchors_matched": sum(
            len(d["preprocessed_anchors_matched"]) for d in benchmark["documents"]
        ),
        "vlm_escalated_docs": sum(1 for d in benchmark["documents"] if d["vlm_escalate"]),
    }

    OUTPUT_JSON.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT_JSON.write_text(json.dumps(benchmark, indent=2, ensure_ascii=False), encoding="utf-8")

    print(f"Saved benchmark to {OUTPUT_JSON}")
    print(
        f"Summary: {benchmark['summary']['total_documents']} docs / {total_pages} pages | "
        f"raw_conf={benchmark['summary']['mean_raw_conf']:.3f} -> prep_conf={benchmark['summary']['mean_preprocessed_conf']:.3f} | "
        f"anchors raw={benchmark['summary']['raw_anchors_matched']}/{benchmark['summary']['total_anchors_checked']} "
        f"-> prep={benchmark['summary']['preprocessed_anchors_matched']}/{benchmark['summary']['total_anchors_checked']} | "
        f"VLM escalated={benchmark['summary']['vlm_escalated_docs']}/{benchmark['summary']['total_documents']}\n"
    )
    print(
        f"{'Bundle':<34} {'File':<42} {'Pg':>2} {'RawC':>5} {'PreC':>5} "
        f"{'Ta%':>5} {'En%':>5} {'ms':>5} {'Recall':>7} {'VLM'}"
    )
    print("-" * 138)
    for d in benchmark["documents"]:
        sc = d["script"]
        print(
            f"{d['bundle']:<34} {d['filename']:<42} {d['page_count']:>2} "
            f"{d['raw_avg_conf']:>5.2f} {d['preprocessed_avg_conf']:>5.2f} "
            f"{sc['tamil_ratio']*100:>4.1f}% {sc['latin_ratio']*100:>4.1f}% "
            f"{d['preprocessed_latency_ms']:>5} {d['preprocessed_recall']:>7} "
            f"{'YES' if d['vlm_escalate'] else 'NO'}"
        )


if __name__ == "__main__":
    main()
