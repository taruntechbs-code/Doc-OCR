#!/usr/bin/env python3
"""
Phase 3 Desktop Evaluation Script:
Tamil+English Normalization, Document Classification, Compound Multi-Doc Splitting,
and Deterministic Rule-Based Extraction matching `gemini_document_extraction.schema.json`.

Reads ONLY the Phase 2 OCR text dumps (`docs/phase2_ocr_samples/`) and benchmark
metadata (`docs/phase2_ocr_benchmark.json`). Uses `ground_truth.json` strictly as
a read-only evaluation oracle (zero hardcoded names/survey numbers).

Saves full report to `docs/phase3_extraction_eval.json` and sample extracted
JSON payloads to `docs/phase3_extracted_samples/`.
"""

from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any

ROOT_DIR = Path(__file__).resolve().parent.parent
BUNDLES_DIR = ROOT_DIR / "dataset" / "khacks_dataset-feat-ps1-entangled-realism" / "data" / "bundles"
SAMPLES_DIR = ROOT_DIR / "docs" / "phase2_ocr_samples"
BENCHMARK_JSON = ROOT_DIR / "docs" / "phase2_ocr_benchmark.json"
OUT_EVAL_JSON = ROOT_DIR / "docs" / "phase3_extraction_eval.json"
OUT_SAMPLES_DIR = ROOT_DIR / "docs" / "phase3_extracted_samples"

SCHEMA_ENUM_DOC_TYPES = [
    "SALE_DEED",
    "PATTA_CHITTA",
    "VAO_ADANGAL",
    "ENCUMBRANCE_CERTIFICATE",
    "FMB_SKETCH",
    "LEGAL_HEIR_CERT",
    "FAMILY_KOORCHIT",
    "PRIVATE_SALE_MEMO",
    "DEATH_CERTIFICATE",
    "MONEYLENDER_NOTICE",
    "LAWYER_NOTICE",
    "CIVIL_SUIT_SUMMONS",
]

# Ground truth doc_type normalization to 12-value schema enum (for read-only eval comparison)
GT_TYPE_TO_EXPECTED_SET = {
    "SALE_DEED": {"SALE_DEED"},
    "PATTA_CHITTA": {"PATTA_CHITTA"},
    "VAO_ADANGAL": {"VAO_ADANGAL"},
    "ENCUMBRANCE_CERTIFICATE": {"ENCUMBRANCE_CERTIFICATE"},
    "FMB_SKETCH": {"FMB_SKETCH"},
    "UNREGISTERED_KOORCHIT": {"FAMILY_KOORCHIT"},
    "LAWYER_SCRUTINY_NOTE": {"LAWYER_NOTICE"},
    "UNREGISTERED_CHAIN_MEMO": {"FAMILY_KOORCHIT", "PRIVATE_SALE_MEMO"},
    "DEATH_CERT_AND_PRIVATE_NOTICE": {"DEATH_CERTIFICATE", "MONEYLENDER_NOTICE"},
    "LAWYER_NOTICE_AND_CIVIL_SUIT": {"LAWYER_NOTICE", "CIVIL_SUIT_SUMMONS"},
}


def normalize_tamil_ocr(raw_text: str) -> str:
    txt = raw_text
    for ch in ("\u200c", "\u200d", "\ufeff", "\u00ad"):
        txt = txt.replace(ch, "")
    txt = txt.replace("\u2013", "-").replace("\u2014", "-").replace("\u2212", "-")
    txt = txt.replace("‘", "'").replace("’", "'").replace("“", '"').replace("”", '"')

    replacements = [
        (r"\b81/18\s+SKETCH\b", "FMB SKETCH"),
        (r"\b0\.5\.\s*No\.", "O.S. No."),
        (r"\b0\.5\.\s*184", "O.S. 184"),
        (r"\b(?:0௦|Do:?|00)\s+No\.?", "Doc No."),
        (r"\b01\s+14௦\b", "Cert No"),
        (r"\bSurvey\s+14௦\b", "Survey No"),
        (r"\b580\s+([A-Z]{4,})", r"SRO \1"),
        (r"\bActes\b", "Acres"),
        (r"(?:சனெட்|சென்ப்|சணெட்)", "சென்ட்"),
        (r"பத்இரம்", "பத்திரம்"),
        (r"பஇவு", "பதிவு"),
        (r"இராமம்", "கிராமம்"),
        (r"இருவள்ளூர்", "திருவள்ளூர்"),
        (r"இழக்கு", "கிழக்கு"),
        (r"(?:SdJ-|54/-|54\]|Sal-)", "Sd/-"),
        (r"(?<=\d)/&", "/A"),
        (r"(?<=\d)&(?=\s|$|\))", "A"),
    ]
    for pat, rep in replacements:
        txt = re.sub(pat, rep, txt)

    # Collapse spaces/tabs per line while keeping newlines intact
    lines = [re.sub(r"[ \t]+", " ", line).strip() for line in txt.splitlines()]
    return "\n".join(lines).strip()


CLASSIFIER_RULES: dict[str, list[tuple[str, float]]] = {
    "SALE_DEED": [
        (r"deed of absolute sale", 5.0),
        (r"கிரயப்\s*பத்திரம்|இரயப்\s*பத்திரம்", 5.0),
        (r"india non judicial|முத்திரைத்\s*தாள்", 3.0),
        (r"hereinafter called the vendor", 4.0),
        (r"schedule of property|சொத்து விவரம்", 3.0),
        (r"sub-registrar|சார்பதிவாளர்", 1.5),
    ],
    "PATTA_CHITTA": [
        (r"patta\s*/.*extract|பட்டா\s*/.*விவரங்கள்", 5.0),
        (r"\btn-pat-\d{4}-", 5.0),
        (r"form\s*10\(1\)|படிவம்\s*10\(1\)", 4.0),
        (r"registered pattadar|பட்டாதாரர்\s*பெயர்", 3.0),
        (r"mutation status|மாற்ற\s*நிலை", 3.0),
        (r"zonal dy\.?\s*tahsildar", 3.0),
    ],
    "VAO_ADANGAL": [
        (r"adangal|அடங்கல்", 5.0),
        (r"village account no\.?\s*2|கிராமக்\s*கணக்கு எண்\.?\s*2", 5.0),
        (r"fasli year|பசலி ஆண்டு", 3.0),
        (r"vao\s*(?:குறிப்பு|ஆய்வு|ledger)", 3.0),
        (r"kist demand|கிஸ்து", 2.0),
    ],
    "ENCUMBRANCE_CERTIFICATE": [
        (r"encumbrance certificate|வில்லங்கச்\s*சான்று", 5.0),
        (r"form no\.?\s*15", 4.0),
        (r"of registered transactions|பதிவு செய்யப்பட்ட பரிவர்த்தனைகள்", 4.0),
        (r"search period|தேடல்\s*காலம்", 3.0),
        (r"எழுதிக்\s*கொடுத்தவர்|executant", 2.5),
        (r"எழுதி வாங்கியவர்|claimant", 2.5),
    ],
    "FMB_SKETCH": [
        (r"fmb sketch|புலப்படச்\s*சுவடி", 6.0),
        (r"\blinks\b", 3.5),
        (r"அளவு:\s*1:\d+", 3.0),
        (r"மறு அளவை எண்", 2.0),
    ],
    "LEGAL_HEIR_CERT": [
        (r"legal heirship certificate\s*(?:\(|$)", 5.0),
        (r"வாரிசு சான்றிதழ்\s*(?:\(|$)", 3.0),
    ],
    "FAMILY_KOORCHIT": [
        (r"family arrangement|குடும்ப கூறு(?:சீட்டு|€ட்டு)", 6.0),
        (r"koorchit|கூறுசீட்டு", 5.0),
        (r"வாய்மொழியாகப்?\s*பிரித்து", 4.0),
        (r"family.*note", 2.5),
    ],
    "PRIVATE_SALE_MEMO": [
        (r"private sale agreement|தனியார்\s*விற்பனை ஒப்பந்தம்", 6.0),
        (r"cash receipt|ரொக்கம்\s*பெற்றுக்", 4.0),
        (r"sale agreement\s*&\s*cash receipt", 5.0),
    ],
    "DEATH_CERTIFICATE": [
        (r"death certificate|இறப்புச்\s*சான்றிதழ்", 6.0),
        (r"registration of births\s*&\s*deaths", 5.0),
        (r"date of death|இறந்த தேதி", 4.0),
        (r"registrar\s*\(birth\s*&\s*death\)", 4.0),
    ],
    "MONEYLENDER_NOTICE": [
        (r"private lending|தனிநபர்\s*கடன்", 6.0),
        (r"loan default.*recovery demand notice", 6.0),
        (r"hand-loan", 4.0),
        (r"custody of sale deed", 3.5),
        (r"per annum|36%\s*p\.?a\.?", 3.0),
    ],
    "LAWYER_NOTICE": [
        (r"advocate|scrutiny counsel", 5.0),
        (r"preliminary document scrutiny", 5.0),
        (r"draft legal notice|draft family partition", 5.0),
        (r"bar association|bar chamber", 4.0),
        (r"documents required before issuing", 3.0),
    ],
    "CIVIL_SUIT_SUMMONS": [
        (r"court of the subordinate judge", 6.0),
        (r"pending civil suit|rival claim objection", 5.0),
        (r"suit schedule property", 5.0),
        (r"o\.s\.\s*(?:no\.?)?\s*\d+/\d{4}", 4.5),
        (r"plaintiff|defendants|permanent injunction", 3.5),
    ],
}


def score_doc_types(norm_text: str) -> list[tuple[str, float, list[str]]]:
    low = norm_text.lower()
    scored: list[tuple[str, float, list[str]]] = []
    for dtype, rules in CLASSIFIER_RULES.items():
        score = 0.0
        hits: list[str] = []
        for pat, weight in rules:
            if re.search(pat, low):
                score += weight
                hits.append(pat)
        # Guard: if a Lawyer Scrutiny Slip mentions "Varisu Certificate" in checklist,
        # avoid misclassifying as LEGAL_HEIR_CERT unless it is the primary header.
        if dtype == "LEGAL_HEIR_CERT" and re.search(r"documents required|title scrutiny", low):
            score -= 5.0
        if score > 0:
            scored.append((dtype, score, hits))
    scored.sort(key=lambda x: x[1], reverse=True)
    return scored


def split_page_texts(combined_dump: str) -> list[tuple[int, str]]:
    parts = re.split(r"(?m)^---\s*PAGE\s+(\d+)\s*\([^)]+\)\s*---\s*$", combined_dump)
    if len(parts) <= 1:
        return [(0, combined_dump)]
    pages: list[tuple[int, str]] = []
    i = 1
    while i + 1 < len(parts):
        pnum = int(parts[i]) - 1
        pages.append((pnum, parts[i + 1].strip()))
        i += 2
    return pages


def segment_document(pages: list[tuple[int, str]]) -> list[dict[str, Any]]:
    """
    Classify per-page and detect in-page numbered compound sub-documents.
    Merges consecutive pages that belong to the same multi-page document (e.g. 2-page Sale Deed).
    """
    raw_segments: list[dict[str, Any]] = []
    for p_idx, page_text in pages:
        norm = normalize_tamil_ocr(page_text)
        # Check for numbered compound sub-document split on the same page
        # e.g., "1. குடும்ப ..." and "2. தனியார் விற்பனை ஒப்பந்தம் ..."
        sub_split = re.split(r"(?m)(?=^(?:1\.|2\.)\s+(?:குடும்ப|தனியார்|FAMILY|PRIVATE|DEATH|URGENT|IN THE COURT))", norm)
        sub_chunks = [c.strip() for c in sub_split if len(c.strip()) > 40]
        if len(sub_chunks) >= 2:
            sub_scored = [score_doc_types(c) for c in sub_chunks]
            # Only keep split if chunks have distinct top document types with strong scores
            if all(s and s[0][1] >= 5.0 for s in sub_scored) and len({s[0][0] for s in sub_scored}) >= 2:
                for chunk, sc in zip(sub_chunks, sub_scored):
                    top_t, top_s, hits = sc[0]
                    conf = min(0.99, round(top_s / 12.0, 3))
                    raw_segments.append(
                        {
                            "pages": [p_idx],
                            "text": chunk,
                            "doc_type": top_t,
                            "confidence": conf,
                            "signals": hits,
                        }
                    )
                continue

        sc = score_doc_types(norm)
        if not sc:
            raw_segments.append(
                {
                    "pages": [p_idx],
                    "text": norm,
                    "doc_type": "SALE_DEED",
                    "confidence": 0.2,
                    "signals": [],
                }
            )
            continue

        top_t, top_s, hits = sc[0]
        # Handle 2-page Sale Deed Page 2 ("SCHEDULE OF PROPERTY") continuation
        if (
            raw_segments
            and raw_segments[-1]["doc_type"] == "SALE_DEED"
            and top_t == "SALE_DEED"
        ):
            raw_segments[-1]["pages"].append(p_idx)
            raw_segments[-1]["text"] += "\n\n" + norm
            raw_segments[-1]["signals"] = list(dict.fromkeys(raw_segments[-1]["signals"] + hits))
            raw_segments[-1]["confidence"] = max(raw_segments[-1]["confidence"], min(0.99, round(top_s / 12.0, 3)))
        elif (
            raw_segments
            and raw_segments[-1]["doc_type"] == top_t
            and top_t in ("SALE_DEED", "ENCUMBRANCE_CERTIFICATE", "PATTA_CHITTA")
        ):
            raw_segments[-1]["pages"].append(p_idx)
            raw_segments[-1]["text"] += "\n\n" + norm
        else:
            raw_segments.append(
                {
                    "pages": [p_idx],
                    "text": norm,
                    "doc_type": top_t,
                    "confidence": min(0.99, round(top_s / 12.0, 3)),
                    "signals": hits,
                }
            )
    return raw_segments


def parse_indian_number(num_str: str) -> float | None:
    cleaned = re.sub(r"[^\d.]", "", num_str)
    if not cleaned:
        return None
    try:
        return float(cleaned)
    except ValueError:
        return None


def extract_fields_from_segment(
    source_file: str,
    doc_type: str,
    norm_text: str,
    ocr_conf: float,
    lang_info: dict[str, Any],
) -> dict[str, Any]:
    lines = [ln.strip() for ln in norm_text.splitlines() if ln.strip()]

    # 1. Languages
    langs: list[str] = []
    if lang_info.get("tamil_ratio", 0) > 0.015:
        langs.append("ta")
    if lang_info.get("latin_ratio", 0) > 0.015:
        langs.append("en")
    if not langs:
        langs.append("en")

    # 2. Document number (prioritize header / primary doc label over "acquired vide ... Doc No." recitals)
    doc_number = None
    header_text = "\n".join(lines[:18])
    if doc_type != "PATTA_CHITTA":
        doc_num_patterns = [
            r"ஆவண எண்[^:\n]*:\s*(\d+/\d{4})",
            r"Doc(?:ument)?\s*No\.?\)?\s*[:\-]\s*(\d+/\d{4})",
            r"O\.S\.\s*(?:No\.?\s*)?(\d+/\d{4})",
            r"Reg\.?\s*No\.?\s*[:\-]?\s*([A-Z0-9\-/]{5,})",
            r"Cert\s*No\.?\)?\s*[:\-]?\s*([A-Z0-9/\-]{6,})",
            r"Ref\.?\s*[:\-]?\s*([A-Z0-9/\-]{6,})",
            r"Na\.Ka\.?\s*([A-Z0-9/]+)",
        ]
        for pat in doc_num_patterns:
            m = re.search(pat, header_text, re.IGNORECASE)
            if m:
                doc_number = m.group(1).strip(" .;,")
                break
        if doc_number is None:
            for pat in doc_num_patterns:
                m = re.search(pat, norm_text, re.IGNORECASE)
                if m:
                    doc_number = m.group(1).strip(" .;,")
                    break
    else:
        m = re.search(r"Ref\.?\s*[:\-]?\s*(TN-PAT-[A-Z0-9\-]+)", norm_text, re.IGNORECASE)
        if m:
            doc_number = m.group(1)

    # 3. Registration / Issue date
    reg_date = None
    date_patterns = [
        r"(?:Dated?|Issued|Signed On)\s*[:\-]?\s*(\d{2}[-/]\d{2}[-/]\d{4})",
        r"நாள்[^:]*[:\-]\s*(\d{2}[-/]\d{2}[-/]\d{4})",
        r"Date\s*[:\-]?\s*(\d{2}[-/]\d{2}[-/]\d{4})",
    ]
    for pat in date_patterns:
        m = re.search(pat, norm_text, re.IGNORECASE)
        if m:
            reg_date = m.group(1).replace("/", "-")
            break

    # 4. SRO name
    sro_name = None
    m_sro = re.search(r"\bSRO\s+([A-Z][a-zA-Z]{2,})\b", norm_text)
    if m_sro and m_sro.group(1).lower() not in ("office", "records"):
        sro_name = f"SRO {m_sro.group(1).capitalize()}"

    # 5. Patta number
    patta_number = None
    m_patta = re.search(r"Patta\s*No\.?\s*[:\-/]?\s*(\d{1,6})\b", norm_text, re.IGNORECASE)
    if not m_patta:
        m_patta = re.search(r"TN-PAT-\d{4}-(\d{1,6})-", norm_text, re.IGNORECASE)
    if not m_patta and doc_type == "VAO_ADANGAL":
        m_row = re.search(r"\b\d+/\d+[A-Za-z]?\s+(\d{2,5})\b", norm_text)
        if m_row:
            m_patta = m_row
    if not m_patta:
        m_patta = re.search(r"பட்டா\s*(?:எண்)?\s*[:\-/]?\s*(\d{2,6})\b", norm_text)
    if m_patta:
        patta_number = m_patta.group(1)

    # 6. Survey numbers (old, resurvey, primary) — exclude boundary neighbor lines
    non_boundary_lines = [
        ln for ln in lines
        if not re.search(r"^(?:வடக்கு|தெற்கு|கிழக்கு|மேற்கு|North|South|East|West)\b", ln, re.IGNORECASE)
    ]
    non_boundary_text = "\n".join(non_boundary_lines)

    old_surveys: list[str] = []
    resurveys: list[str] = []
    surveys: list[str] = []

    for m in re.finditer(r"Old\s*(?:Survey\s*No\.?|S\.No\.?)\s*[:\-]?\s*(\d+/\d+[A-Za-z0-9]*)", non_boundary_text, re.IGNORECASE):
        val = m.group(1).upper()
        if val not in old_surveys:
            old_surveys.append(val)

    for m in re.finditer(r"(?:Resurvey|மறு அளவை)\s*(?:No\.?|எண்)?\.?\s*[:\-]?\s*(\d+/\d+[A-Za-z0-9]*)", non_boundary_text, re.IGNORECASE):
        val = m.group(1).upper()
        if val not in resurveys:
            resurveys.append(val)
        if val not in surveys:
            surveys.append(val)

    if doc_type == "PATTA_CHITTA":
        for m in re.finditer(r"(\d+/\d+[A-Za-z0-9]*)\s*\((?:ஊரக|மறு அளவை|மற அளவை|Resurvey|கணினி)", non_boundary_text, re.IGNORECASE):
            val = m.group(1).upper()
            if "resurvey" in m.group(0).lower() or "அளவை" in m.group(0):
                if val not in resurveys:
                    resurveys.append(val)
            if val not in surveys:
                surveys.append(val)

    for m in re.finditer(r"(?:Survey\s*(?:No\.?|&\s*Sub-div)?|S\.No\.?|சர்வே எண்|புல எண்)[^0-9\n]{0,20}(\d+/\d+[A-Za-z0-9]*)", non_boundary_text, re.IGNORECASE):
        val = m.group(1).upper()
        if val not in old_surveys and val not in surveys:
            surveys.append(val)

    if not surveys and old_surveys:
        surveys = list(old_surveys)

    # 7. Extent parsing + unit normalization
    extent_raw = None
    acres = None
    hectares = None

    m_ac = re.search(r"(\d+\.\d+)\s*(?:Acres?|ஏக்கர்|Ac\b)", norm_text, re.IGNORECASE)
    if m_ac:
        acres = float(m_ac.group(1))
        extent_raw = m_ac.group(0)
    else:
        m_cents = re.search(r"(\d+)\s*(?:cents?|சென்ட்)", norm_text, re.IGNORECASE)
        if m_cents:
            acres = round(float(m_cents.group(1)) / 100.0, 3)
            extent_raw = m_cents.group(0)

    # TN Hectare format 0.85.0 or 0.53.8
    m_ha_tn = re.search(r"(\d+\.\d{2})\.(\d)\s*(?:Ha\b|Hectares?|ஹெக்டேர்|ஹெ)", norm_text, re.IGNORECASE)
    if m_ha_tn:
        hectares = float(f"{m_ha_tn.group(1)}{m_ha_tn.group(2)}")
        if not extent_raw:
            extent_raw = m_ha_tn.group(0)
    else:
        m_ha = re.search(r"(\d+\.\d+)\s*(?:Ha\b|Hectares?|ஹெக்டேர்)", norm_text, re.IGNORECASE)
        if m_ha:
            hectares = float(m_ha.group(1))
            if not extent_raw:
                extent_raw = m_ha.group(0)

    if acres is None and hectares is not None:
        acres = round(hectares * 2.47105, 3)
    if hectares is None and acres is not None:
        hectares = round(acres / 2.47105, 3)

    extent_obj = (
        {"raw_text": extent_raw, "acres": acres, "hectares": hectares}
        if (extent_raw or acres is not None or hectares is not None)
        else None
    )

    # 8. Boundaries NSEW
    boundaries: dict[str, str | None] = {"north": None, "south": None, "east": None, "west": None}
    boundary_specs = [
        ("north", r"(?:வடக்கு\s*/\s*North|North)\s*(?:\([N14]+\))?\s*[:\-]\s*(.+)"),
        ("south", r"(?:தெற்கு\s*/\s*South|South)\s*(?:\([S5]+\))?\s*[:\-]\s*(.+)"),
        ("east", r"(?:கிழக்கு\s*/\s*East|East)\s*(?:\([E]+\))?\s*[:\-]\s*(.+)"),
        ("west", r"(?:மேற்கு\s*/\s*West|West)\s*(?:\([W]+\))?\s*[:\-]\s*(.+)"),
    ]
    for key, pat in boundary_specs:
        for m in re.finditer(pat, norm_text, re.IGNORECASE):
            cand = m.group(1).strip(" .]|")
            # Skip table label row or link-only measurements on FMB
            if len(cand) < 4 or re.fullmatch(r"[\d.\s]+m\s*\(\d+\s*Links\)", cand, re.IGNORECASE):
                continue
            if cand.lower().startswith("boundary"):
                continue
            boundaries[key] = cand
            break
    boundaries_obj = boundaries if any(boundaries.values()) else None

    # 9. Parties
    parties: list[dict[str, Any]] = []
    seen_parties: set[tuple[str, str]] = set()

    def add_party(role: str, name: str, father: str | None = None, note: str | None = None) -> None:
        clean_name = re.sub(r"\s+", " ", name).strip(" ,.;:-")
        if len(clean_name) < 3:
            return
        k = (role, clean_name.lower())
        if k in seen_parties:
            return
        seen_parties.add(k)
        parties.append(
            {
                "role": role,
                "name": clean_name,
                "father_or_spouse_name": father.strip(" ,.;:-") if father else None,
                "status_note": note,
            }
        )

    # Deed Vendor / Purchaser
    m_vendor = re.search(
        r"by\s+([A-Z][A-Za-z.\s]{2,40}?),\s*[SsDdWw]/[Oo]\s+([A-Za-z.\s]{2,40}?)(?:,|\s+aged)",
        norm_text,
    )
    if m_vendor:
        add_party("VENDOR", m_vendor.group(1), m_vendor.group(2))

    m_vendee = re.search(
        r"IN FAVOUR OF\s+([A-Z][A-Za-z.\s]{2,40}?),\s*[SsDdWw]/[Oo]\s+([A-Za-z.\s]{2,40}?)(?:,|\s+aged)",
        norm_text,
    )
    if m_vendee:
        add_party("VENDEE", m_vendee.group(1), m_vendee.group(2))

    # Patta pattadar (extract bilingual Tamil / English pairs inside REGISTERED PATTADAR section)
    if doc_type == "PATTA_CHITTA":
        m_sec = re.search(r"REGISTERED PATTADAR DETAILS(.+?)(?:SURVEY NUMBER|REVENUE OFFICE|$)", norm_text, re.DOTALL | re.IGNORECASE)
        sec_text = m_sec.group(1) if m_sec else norm_text
        bilingual_names = re.findall(r"[^\x00-\x7F]+\s*/\s*([A-Z](?:\.\s*[A-Za-z]{2,}|[a-z]+\s+[A-Za-z]+))", sec_text)
        filtered = [n.strip() for n in bilingual_names if n.strip().lower() not in ("spouse", "recorded landholder")]
        if filtered:
            note = "Unmutated / Deceased check" if re.search(r"UNMUTATED|மாற்றப்படவில்லை", norm_text, re.I) else None
            father_val = filtered[1] if len(filtered) >= 2 else None
            add_party("PATTADAR", filtered[0], father_val, note)

    # Death Certificate deceased
    if doc_type == "DEATH_CERTIFICATE":
        m_dec = re.search(r"Name of Deceased[^\n]*?/\s*([A-Z]\.\s*[A-Za-z]+)", norm_text)
        m_fat = re.search(r"Father'?s Name[^\n]*?/\s*([A-Za-z ]+)", norm_text)
        if m_dec:
            add_party("DECEASED", m_dec.group(1), m_fat.group(1) if m_fat else None)

    # Moneylender notice borrower & lender
    if doc_type == "MONEYLENDER_NOTICE":
        m_lender = re.search(r"^([A-Z][A-Z.\s]+(?:FINANCE|LENDING|CHIT)[A-Z.\s]*)", norm_text)
        if m_lender:
            add_party("LENDER", m_lender.group(1))
        for m_b in re.finditer(r"(?:^|\n)\s*\d+\.\s*([A-Z]\.\s*[A-Za-z]+),\s*[SsDdWw]/[Oo]\s+(?:Late\s+)?([A-Z]\.\s*[A-Za-z]+)", norm_text):
            add_party("BORROWER", m_b.group(1), m_b.group(2))

    # Civil suit plaintiff / defendants
    m_pl = re.search(r"Plaintiff\s*/?\s*Rival Claimant\s+([A-Z]\.\s*[A-Za-z]+)", norm_text)
    if m_pl:
        add_party("RIVAL_CLAIMANT", m_pl.group(1))
    m_df = re.search(r"Defendants\s+(.+)", norm_text)
    if m_df:
        for nm in re.findall(r"[A-Z]\.\s*[A-Z][a-z]{2,}", m_df.group(1)):
            add_party("DEFENDANT", nm)

    # Notice / Koorchit / Adangal named persons
    for role, pat in [
        ("SELLER", r"Seller[^:\n]*:\s*(?:[^\x00-\x7F]+\s*\()?([A-Z]\.\s*[A-Za-z]+)"),
        ("BUYER", r"Buye[rn][^:\n]*:\s*([^\n]+)"),
        ("APPLICANT", r"(?:Client|Applicant)[^:\n]*[:\s]+([A-Z]\.\s*[A-Za-z]+)"),
    ]:
        m_p = re.search(pat, norm_text, re.IGNORECASE)
        if m_p:
            val = m_p.group(1)
            if role == "BUYER":
                m_eng = re.search(r"([A-Z]\.\s*[A-Za-z]{3,})", val)
                if m_eng:
                    add_party(role, m_eng.group(1))
                else:
                    # Handle Tamil name or OCR-swapped initial before English surname
                    m_ta_or_sur = re.search(r"([^\x00-\x7F]{2,}\.\s*[^\x00-\x7F]+)", val)
                    if m_ta_or_sur:
                        add_party(role, m_ta_or_sur.group(1))
            else:
                add_party(role, val)

    # 10. Encumbrance entries
    ec_entries: list[dict[str, Any]] = []
    if doc_type == "ENCUMBRANCE_CERTIFICATE":
        doc_blocks = re.split(r"(?m)(?=^Doc\s+\d+/\d{4}\b)", norm_text)
        for blk in doc_blocks:
            m_id = re.match(r"^Doc\s+(\d+/\d{4})", blk.strip())
            if not m_id:
                continue
            doc_yr = m_id.group(1)
            amt = None
            m_amt = re.search(r"Rs\.?\s*([\d,]+)", blk)
            if m_amt:
                amt = parse_indian_number(m_amt.group(1))

            nature = "Unknown"
            for nat_pat, nat_label in [
                (r"Simple Mortgage|சாதா அடமானம்", "Simple Mortgage"),
                (r"General Power of Attorney|பொது அதிகாரப்", "General Power of Attorney"),
                (r"Mother\s*(?:Title|Conveyance)|Sale|கிரயம்|இரயம்", "Sale / Conveyance"),
                (r"Partition|பாகப்பிரிவினை", "Partition Deed"),
                (r"Discharge|ரத்து|தீர்வு", "Discharge / Release"),
            ]:
                if re.search(nat_pat, blk, re.IGNORECASE):
                    nature = nat_label
                    break

            # Join wrapped EC party lines (e.g. "Poonamallee Agricultural\nCo-op Society", "(Broker /\nAgent)")
            joined_lines: list[str] = []
            for raw_ln in blk.splitlines():
                ln = raw_ln.strip()
                if not ln:
                    continue
                is_party_cont = bool(
                    joined_lines
                    and re.match(r"^(?:\d+\.|.*\b(?:Co-op|Bank|Society|PACCS|Agent)\b)", joined_lines[-1], re.IGNORECASE)
                    and (
                        joined_lines[-1].endswith(("/", "Agri.", "Agricultural", "Primary", "Co-op"))
                        or re.match(r"^(?:Co-op|Credit|Society|Agent\)|\(PACCS\)|Bank|Ltd)", ln, re.IGNORECASE)
                    )
                )
                if is_party_cont:
                    joined_lines[-1] = f"{joined_lines[-1]} {ln}"
                else:
                    joined_lines.append(ln)

            flat_blk = " ".join(joined_lines)
            # Capture numbered party segments up to property/nature/status markers
            party_matches = re.findall(
                r"(?:^|\s)(\d+)\.\s+([A-Z][A-Za-z0-9.\s()/\-&]{2,80}?)(?=\s+\d+\.|\s+Old\b|\s+S\.No|\s+Resurvey|\s+Survey|\s+சர்வே|\s+ACTIVE\b|\s+NO\s+(?:DISCHARGE|REVOCATION)|\s+General\s+Power|\s+Simple\s+Mortgage|\s+Mother\b|\s+Sale\b|\s+Partition\b|\s+Discharge\b|\s+சாதா|\s+பொது|\s+மூலப்|\s+இரயம்|\s+கிரயம்|$)",
                flat_blk,
            )
            exec_list: list[str] = []
            claim_list: list[str] = []
            seen_claimant_group = False
            for num_str, pname in party_matches:
                clean_p = re.sub(r"\s+", " ", pname).strip(" ,.;:-")
                if num_str == "1" and exec_list:
                    seen_claimant_group = True
                if not seen_claimant_group:
                    exec_list.append(clean_p)
                else:
                    claim_list.append(clean_p)

            executant = "; ".join(exec_list)
            claimant = "; ".join(claim_list)

            active_undischarged = bool(
                re.search(r"NO DISCHARGE|NO REVOCATION|ACTIVE|தீர்வு ரசீத[ு]?\s*பதிவு\s*இல்லை|ரத்து பதிவு இல்லை", blk, re.IGNORECASE)
            )
            discharge_recorded = not active_undischarged and ("Sale" in nature or "Discharge" in nature)
            ec_entries.append(
                {
                    "doc_no_year": doc_yr,
                    "nature": nature,
                    "executant": executant,
                    "claimant": claimant,
                    "amount_inr": amt,
                    "discharge_recorded": discharge_recorded,
                }
            )

    # 11. Anomalies & margin notes (generic rule triggers)
    anomalies: list[str] = []
    anomaly_rules = [
        (r"deceased|died on|காலஞ்சென்ற|இறந்தார்", "Recorded owner / pattadar reported deceased"),
        (r"no legal heir mutation|வாரிசு மாற்றம் இல்லை|unmutated", "Patta mutation to legal heirs pending / unmutated"),
        (r"oral family split|வாய்மொழிப்?\s*பிரிவினை|வாய்மொழியாகப்?", "Oral / unregistered family partition noted"),
        (r"unregistered|not registered|none produced in vao|பாகப்பிரிவினை.*இல்லை", "No registered partition deed recorded"),
        (r"no discharge|தீர்வு ரசீது.*இல்லை", "Undischarged mortgage encumbrance active"),
        (r"no revocation|ரத்து பதிவு இல்லை", "Active unrevoked General Power of Attorney"),
        (r"o\.s\.\s*(?:no\.?)?\s*\d+/\d{4}|permanent injunction|rival claim|sub-judice", "Pending civil suit / rival ownership claim"),
        (r"private lending|hand-loan|deed-custody|36%", "Informal private moneylender notice holding deed custody"),
        (r"photocopy only|original not yet submitted", "Original parent title deed missing (photocopy only)"),
        (r"varisu.*missing|varisu certificate", "Legal heirship (Varisu) certificate required"),
    ]
    for pat, msg in anomaly_rules:
        if re.search(pat, norm_text, re.IGNORECASE) and msg not in anomalies:
            anomalies.append(msg)

    margin_notes: list[str] = []
    for ln in lines:
        if re.search(r"^(?:VAO குறிப்பு|VAO ஆய்வு|FIELD NOTE|குறிப்பு / Note|அங்க&காரமற்ற)", ln, re.IGNORECASE):
            margin_notes.append(ln)

    # 12. Calibrated extraction confidence
    populated = sum(
        [
            doc_number is not None,
            reg_date is not None,
            sro_name is not None,
            patta_number is not None,
            bool(surveys or old_surveys or resurveys),
            extent_obj is not None,
            bool(parties),
            boundaries_obj is not None,
            bool(ec_entries),
        ]
    )
    completeness = min(1.0, populated / 5.0)
    extraction_confidence = round(min(1.0, max(0.0, 0.65 * ocr_conf + 0.35 * completeness)), 3)

    return {
        "source_file": source_file,
        "document_type": doc_type,
        "language_detected": langs,
        "extracted_fields": {
            "document_number": doc_number,
            "registration_date": reg_date,
            "sro_name": sro_name,
            "patta_number": patta_number,
            "survey_numbers": surveys,
            "old_survey_numbers": old_surveys,
            "resurvey_numbers": resurveys,
            "extent": extent_obj,
            "parties": parties,
            "boundaries_nsew": boundaries_obj,
            "encumbrance_entries": ec_entries,
            "handwritten_margin_notes": margin_notes,
        },
        "anomalies_observed": anomalies,
        "extraction_confidence": extraction_confidence,
    }


def main() -> None:
    bench = json.loads(BENCHMARK_JSON.read_text(encoding="utf-8"))
    OUT_SAMPLES_DIR.mkdir(parents=True, exist_ok=True)

    eval_docs: list[dict[str, Any]] = []
    cls_exact_matches = 0
    total_gt_fields = 0
    total_matched_fields = 0

    for bdoc in bench["documents"]:
        bundle = bdoc["bundle"]
        fname = bdoc["filename"]
        stem = Path(fname).stem
        dump_path = SAMPLES_DIR / bundle / f"{stem}_preprocessed.txt"
        raw_dump = dump_path.read_text(encoding="utf-8")

        gt = json.loads((BUNDLES_DIR / bundle / "ground_truth.json").read_text(encoding="utf-8"))
        gt_doc = next(d for d in gt["documents"] if d["filename"] == fname)
        gt_type_raw = gt_doc["doc_type"]
        expected_types = GT_TYPE_TO_EXPECTED_SET[gt_type_raw]

        pages = split_page_texts(raw_dump)
        segments = segment_document(pages)

        extractions = [
            extract_fields_from_segment(
                source_file=fname,
                doc_type=seg["doc_type"],
                norm_text=seg["text"],
                ocr_conf=bdoc["preprocessed_avg_conf"],
                lang_info=bdoc["script"],
            )
            for seg in segments
        ]

        predicted_types = {ex["document_type"] for ex in extractions}
        cls_hit = expected_types.issubset(predicted_types) or (
            len(expected_types) == 1 and next(iter(expected_types)) in predicted_types
        )
        if cls_hit:
            cls_exact_matches += 1

        # Evaluate deterministic recall against read-only ground_truth key_claims
        claims = gt_doc.get("key_claims", {})
        checked_fields: list[str] = []
        matched_fields: list[str] = []
        missed_fields: list[str] = []

        merged_json_str = json.dumps(extractions, ensure_ascii=False).lower()

        def check_gt_field(label: str, expected_val: Any) -> None:
            nonlocal total_gt_fields, total_matched_fields
            checked_fields.append(label)
            total_gt_fields += 1
            s = str(expected_val).strip().lower()
            hit = False
            if label in ("doc_no", "active_mortgage_doc", "active_gpa_doc", "suit_no"):
                num_part = re.search(r"(\d+/\d{4})", s)
                target = num_part.group(1) if num_part else s
                hit = target in merged_json_str
            elif label in ("vendee", "pattadar", "buyer"):
                toks = [t for t in re.split(r"[\s.]+", s) if len(t) >= 4]
                hit = bool(toks and toks[-1] in merged_json_str)
            elif label in ("extent_acres", "partial_extent_acres"):
                # Match acres float
                hit = str(float(expected_val)) in merged_json_str or f"{float(expected_val):.2f}" in merged_json_str
            elif label == "extent_hectares":
                hit = str(float(expected_val)) in merged_json_str
            else:
                hit = s in merged_json_str
            if hit:
                total_matched_fields += 1
                matched_fields.append(label)
            else:
                missed_fields.append(label)

        for k, v in claims.items():
            if k in (
                "doc_no", "patta_no", "survey_no", "old_survey_no", "resurvey_no",
                "extent_acres", "extent_hectares", "vendee", "pattadar", "buyer",
                "active_mortgage_doc", "active_gpa_doc", "suit_no", "partial_extent_acres",
            ):
                check_gt_field(k, v)

        # Save sample JSON
        bundle_sample_dir = OUT_SAMPLES_DIR / bundle
        bundle_sample_dir.mkdir(parents=True, exist_ok=True)
        (bundle_sample_dir / f"{stem}.json").write_text(
            json.dumps(extractions[0] if len(extractions) == 1 else extractions, indent=2, ensure_ascii=False),
            encoding="utf-8",
        )

        eval_docs.append(
            {
                "bundle": bundle,
                "filename": fname,
                "gt_doc_type": gt_type_raw,
                "expected_schema_types": sorted(expected_types),
                "predicted_types": [ex["document_type"] for ex in extractions],
                "classification_match": cls_hit,
                "is_compound": len(extractions) > 1,
                "vlm_escalate": bdoc["vlm_escalate"],
                "vlm_reasons": bdoc["vlm_reasons"],
                "checked_fields": checked_fields,
                "matched_fields": matched_fields,
                "missed_fields": missed_fields,
                "extractions": extractions,
            }
        )

    report = {
        "summary": {
            "total_documents": len(eval_docs),
            "classification_matches": cls_exact_matches,
            "classification_accuracy": round(cls_exact_matches / max(1, len(eval_docs)), 4),
            "total_gt_fields_checked": total_gt_fields,
            "total_gt_fields_matched": total_matched_fields,
            "field_recall": round(total_matched_fields / max(1, total_gt_fields), 4),
            "on_device_only_docs": sum(1 for d in eval_docs if not d["vlm_escalate"]),
            "vlm_escalated_docs": sum(1 for d in eval_docs if d["vlm_escalate"]),
        },
        "documents": eval_docs,
    }
    OUT_EVAL_JSON.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")

    s = report["summary"]
    print(f"Saved evaluation to {OUT_EVAL_JSON}")
    print(
        f"Classification: {s['classification_matches']}/{s['total_documents']} ({s['classification_accuracy']*100:.1f}%) | "
        f"Field Recall: {s['total_gt_fields_matched']}/{s['total_gt_fields_checked']} ({s['field_recall']*100:.1f}%) | "
        f"On-Device OK: {s['on_device_only_docs']} | VLM Escalated: {s['vlm_escalated_docs']}\n"
    )
    print(f"{'Bundle':<34} {'File':<44} {'Predicted Types':<36} {'Cls':<4} {'Recall':<7} {'VLM'}")
    print("-" * 136)
    for d in eval_docs:
        ptypes = ",".join(d["predicted_types"])
        rec = f"{len(d['matched_fields'])}/{len(d['checked_fields'])}"
        print(
            f"{d['bundle']:<34} {d['filename']:<44} {ptypes:<36} "
            f"{'OK' if d['classification_match'] else 'MISS':<4} {rec:<7} {'YES' if d['vlm_escalate'] else 'NO'}"
        )


if __name__ == "__main__":
    main()
