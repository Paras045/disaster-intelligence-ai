#!/usr/bin/env python3
"""Fetch and filter geoBoundaries India ADM2 features to Maharashtra."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from urllib.request import Request, urlopen

from shapely.geometry import shape

API_ROOT = "https://www.geoboundaries.org/api/current/gbOpen/IND"
EXPECTED_DISTRICTS = 36


def fetch_json(url: str) -> dict:
    request = Request(url, headers={"User-Agent": "disaster-intelligence-platform"})
    with urlopen(request, timeout=60) as response:
        return json.load(response)


def download_level(level: str) -> tuple[dict, dict]:
    metadata = fetch_json(f"{API_ROOT}/{level}/")
    url = metadata.get("gjDownloadURL")
    if not url:
        raise ValueError(f"geoBoundaries did not provide a GeoJSON URL for {level}")
    return metadata, fetch_json(url)


def filter_maharashtra_districts(
    state_data: dict,
    district_data: dict,
) -> list[dict]:
    states = [
        feature
        for feature in state_data["features"]
        if feature.get("properties", {}).get("shapeName") == "Maharashtra"
    ]
    if len(states) != 1:
        raise ValueError(
            f"Expected one Maharashtra ADM1 feature; found {len(states)}"
        )

    maharashtra = shape(states[0]["geometry"])
    districts = []
    for feature in district_data["features"]:
        geometry = shape(feature["geometry"])
        if not maharashtra.covers(geometry.representative_point()):
            continue

        districts.append(feature)

    districts.sort(
        key=lambda feature: feature["properties"]["shapeName"]
    )
    return districts


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--output",
        type=Path,
        default=Path(__file__).resolve().parents[1]
        / "datasets"
        / "boundaries"
        / "maharashtra-districts.geojson",
    )
    args = parser.parse_args()

    state_metadata, state_data = download_level("ADM1")
    district_metadata, district_data = download_level("ADM2")
    if district_metadata.get("boundaryYear") != "2021":
        raise ValueError(
            "Expected 2021 India ADM2 boundaries; received "
            f"{district_metadata.get('boundaryYear')!r}"
        )
    if (
        district_metadata.get("boundaryLicense")
        != "Open Data Commons Open Database License 1.0"
    ):
        raise ValueError("Unexpected geoBoundaries ADM2 license")

    districts = filter_maharashtra_districts(state_data, district_data)
    names = [feature["properties"]["shapeName"] for feature in districts]
    print(f"Maharashtra district count: {len(names)}")
    for name in names:
        print(f"- {name}")
    if len(names) != EXPECTED_DISTRICTS:
        raise ValueError(
            f"Expected {EXPECTED_DISTRICTS} Maharashtra districts; found {len(names)}"
        )

    output = {
        "type": "FeatureCollection",
        "name": "geoBoundaries-IND-ADM2-Maharashtra",
        "metadata": {
            "source": district_metadata["boundarySource"],
            "source_url": district_metadata["boundarySourceURL"],
            "boundary_year": district_metadata["boundaryYear"],
            "license": district_metadata["boundaryLicense"],
            "license_url": district_metadata["licenseSource"],
            "filter": "district representative point covered by the geoBoundaries India ADM1 Maharashtra geometry",
            "filter_boundary_source": state_metadata["boundarySource"],
            "filter_boundary_year": state_metadata["boundaryYear"],
            "filter_boundary_license": state_metadata["boundaryLicense"],
        },
        "features": districts,
    }

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(output, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8",
    )
    print(f"Wrote {len(districts)} districts to {args.output}")


if __name__ == "__main__":
    main()
