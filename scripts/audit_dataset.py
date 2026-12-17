#!/usr/bin/env python3
"""
Phase 1 Dataset & Schema Audit Script for Tangled Land Records.

Audits all 4 bundles under dataset/khacks_dataset-feat-ps1-entangled-realism/data/bundles:
- PDFs: page count, page dimensions (pts), embedded selectable text vs scanned raster images only
- PNGs: resolution (WxH), color mode & channels, file size (MB), Laplacian variance (blur),
        luminance percentiles (p5, p25, p50, p75, p95, spread p95-p5)
- ground_truth.json: existence and counts of key sections

Saves machine-readable output to docs/phase1_dataset_audit.json and prints summary tables.
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import cv2
import numpy as np
import pymupdf
from PIL import Image

ROOT_DIR = Path(__file__).resolve().parent.parent
BUNDLES_DIR = ROOT_DIR / "dataset" / "khacks_dataset-feat-ps1-entangled-realism" / "data" / "bundles"
OUTPUT_JSON = ROOT_DIR / "docs" / "phase1_dataset_audit.json"

TARGET_BUNDLES = [
    "bundle_a_unpartitioned_estate",
    "bundle_b_boundary_drift",
    "bundle_c_clean_control",
    "bundle_d_heavily_entangled_estate",
]


def audit_pdf(pdf_path: Path) -> dict[str, Any]:
    doc = pymupdf.open(pdf_path)
    pages_info: list[dict[str, Any]] = []
    total_text_chars = 0
    total_images = 0

    for idx, page in enumerate(doc):
        rect = page.rect
        text = page.get_text("text").strip()
        text_chars = len(text)
        images = page.get_images(full=True)
        image_count = len(images)
        total_text_chars += text_chars
        total_images += image_count
        pages_info.append(
            {
                "page": idx + 1,
                "width_pt": round(float(rect.width), 2),
                "height_pt": round(float(rect.height), 2),
                "width_in": round(float(rect.width) / 72.0, 2),
                "height_in": round(float(rect.height) / 72.0, 2),
                "text_chars": text_chars,
                "embedded_images": image_count,
            }
        )

    if total_text_chars > 0 and total_images == 0:
        content_kind = "EMBEDDED_TEXT_ONLY"
    elif total_text_chars > 0 and total_images > 0:
        content_kind = "HYBRID_TEXT_AND_RASTER"
    elif total_text_chars == 0 and total_images > 0:
        content_kind = "SCANNED_RASTER_ONLY"
    else:
        content_kind = "EMPTY_OR_VECTOR_ONLY"

    unique_dims = sorted({(p["width_pt"], p["height_pt"]) for p in pages_info})
    file_size_mb = round(pdf_path.stat().st_size / (1024 * 1024), 4)
    page_count = len(doc)
    doc.close()

    return {
        "filename": pdf_path.name,
        "file_size_mb": file_size_mb,
        "page_count": page_count,
        "unique_dimensions_pt": [f"{w}x{h}" for w, h in unique_dims],
        "has_selectable_text": total_text_chars > 0,
        "total_text_chars": total_text_chars,
        "total_embedded_images": total_images,
        "content_kind": content_kind,
        "pages": pages_info,
    }


def audit_png(png_path: Path) -> dict[str, Any]:
    file_size_mb = round(png_path.stat().st_size / (1024 * 1024), 4)
    with Image.open(png_path) as img:
        width, height = img.size
        mode = img.mode
        channels = len(img.getbands())
        gray_img = img.convert("L")
        gray_arr = np.asarray(gray_img, dtype=np.uint8)

    laplacian_var = float(cv2.Laplacian(gray_arr, cv2.CV_64F).var())
    p1, p5, p25, p50, p75, p95, p99 = [
        round(float(v), 2) for v in np.percentile(gray_arr, [1, 5, 25, 50, 75, 95, 99])
    ]
    mean_luma = round(float(gray_arr.mean()), 2)
    std_luma = round(float(gray_arr.std()), 2)

    return {
        "filename": png_path.name,
        "width_px": width,
        "height_px": height,
        "resolution": f"{width}x{height}",
        "color_mode": mode,
        "channels": channels,
        "file_size_mb": file_size_mb,
        "blur_laplacian_variance": round(laplacian_var, 2),
        "luminance_stats": {
            "mean": mean_luma,
            "std": std_luma,
            "p1": p1,
            "p5": p5,
            "p25": p25,
            "p50": p50,
            "p75": p75,
            "p95": p95,
            "p99": p99,
            "contrast_spread_p95_p5": round(p95 - p5, 2),
        },
    }


def audit_ground_truth(gt_path: Path) -> dict[str, Any]:
    if not gt_path.exists():
        return {"exists": False}

    with gt_path.open("r", encoding="utf-8") as f:
        data = json.load(f)

    return {
        "exists": True,
        "top_level_keys": list(data.keys()),
        "bundle_id": data.get("bundle_id"),
        "case_type": data.get("case_type"),
        "language_detected": data.get("language_detected", []),
        "counts": {
            "legal_heirs": len(data.get("legal_heirs", [])),
            "documents": len(data.get("documents", [])),
            "discrepancies": len(data.get("discrepancies", [])),
            "expected_discrepancy_count": data.get("expected_outcome", {}).get("discrepancy_count"),
            "blocking_conditions": len(
                data.get("expected_outcome", {})
                .get("temenos_collateral_bridge", {})
                .get("blockingConditions", [])
            ),
            "resolution_path_steps": len(
                data.get("readiness_assessment", {}).get("resolution_path", [])
            ),
        },
        "expected_collateral_status": data.get("expected_outcome", {}).get("collateral_status"),
        "expected_bankability_score": data.get("expected_outcome", {}).get("bankability_score"),
    }


def main() -> None:
    if not BUNDLES_DIR.exists():
        raise FileNotFoundError(f"Bundles directory not found: {BUNDLES_DIR}")

    report: dict[str, Any] = {
        "bundles_root": str(BUNDLES_DIR.relative_to(ROOT_DIR)).replace("\\", "/"),
        "bundles": {},
    }

    for bundle_name in TARGET_BUNDLES:
        bundle_dir = BUNDLES_DIR / bundle_name
        if not bundle_dir.exists():
            raise FileNotFoundError(f"Expected bundle not found: {bundle_dir}")

        pdfs = [audit_pdf(p) for p in sorted(bundle_dir.glob("*.pdf"))]
        pngs = [audit_png(p) for p in sorted(bundle_dir.glob("*.png"))]
        gt = audit_ground_truth(bundle_dir / "ground_truth.json")

        report["bundles"][bundle_name] = {
            "pdf_count": len(pdfs),
            "png_count": len(pngs),
            "pdfs": pdfs,
            "pngs": pngs,
            "ground_truth": gt,
        }

    OUTPUT_JSON.parent.mkdir(parents=True, exist_ok=True)
    with OUTPUT_JSON.open("w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)

    print(f"Saved audit report to {OUTPUT_JSON}\n")

    print("=== PDF AUDIT SUMMARY ===")
    print(f"{'Bundle':<36} {'File':<42} {'Pages':>5} {'Dims (pt)':<16} {'Chars':>6} {'Imgs':>5} {'Content Kind'}")
    print("-" * 138)
    for bname, bdata in report["bundles"].items():
        for p in bdata["pdfs"]:
            dims = ",".join(p["unique_dimensions_pt"])
            print(
                f"{bname:<36} {p['filename']:<42} {p['page_count']:>5} "
                f"{dims:<16} {p['total_text_chars']:>6} {p['total_embedded_images']:>5} {p['content_kind']}"
            )

    print("\n=== PNG AUDIT SUMMARY ===")
    print(
        f"{'Bundle':<36} {'File':<40} {'WxH':<11} {'Mode(Ch)':<9} {'Size(MB)':>8} "
        f"{'LapVar':>9} {'p5':>6} {'p50':>6} {'p95':>6} {'Spread':>7}"
    )
    print("-" * 148)
    for bname, bdata in report["bundles"].items():
        for g in bdata["pngs"]:
            lum = g["luminance_stats"]
            mode_ch = f"{g['color_mode']}({g['channels']})"
            print(
                f"{bname:<36} {g['filename']:<40} {g['resolution']:<11} {mode_ch:<9} "
                f"{g['file_size_mb']:>8.4f} {g['blur_laplacian_variance']:>9.2f} "
                f"{lum['p5']:>6.1f} {lum['p50']:>6.1f} {lum['p95']:>6.1f} {lum['contrast_spread_p95_p5']:>7.1f}"
            )

    print("\n=== GROUND TRUTH SUMMARY ===")
    print(
        f"{'Bundle':<36} {'Exists':<7} {'CaseType':<27} {'Docs':>4} {'Heirs':>5} "
        f"{'Discrep':>7} {'Status':<19} {'Score':>5}"
    )
    print("-" * 120)
    for bname, bdata in report["bundles"].items():
        gt = bdata["ground_truth"]
        if not gt["exists"]:
            print(f"{bname:<36} {'False':<7}")
            continue
        c = gt["counts"]
        print(
            f"{bname:<36} {'True':<7} {str(gt['case_type']):<27} {c['documents']:>4} "
            f"{c['legal_heirs']:>5} {c['discrepancies']:>7} "
            f"{str(gt['expected_collateral_status']):<19} {str(gt['expected_bankability_score']):>5}"
        )


if __name__ == "__main__":
    main()
