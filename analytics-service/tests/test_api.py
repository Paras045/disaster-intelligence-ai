import unittest
from urllib.parse import quote

from fastapi.testclient import TestClient

from src.api import app


class ApiEndpointTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.client = TestClient(app)

    def test_root_reports_service(self):
        response = self.client.get("/")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["status"], "running")

    def test_health_endpoint_is_lightweight(self):
        response = self.client.get("/health")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["status"], "ok")

    def test_river_summary_has_expected_dataset_counts(self):
        response = self.client.get("/api/summary")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["total_records"], 332345)
        self.assertEqual(response.json()["total_stations"], 93)

    def test_station_list_includes_coordinates_and_discharge_metadata(self):
        response = self.client.get("/api/stations")

        self.assertEqual(response.status_code, 200)
        stations = response.json()
        self.assertEqual(len(stations), 93)
        self.assertIn("latitude", stations[0])
        self.assertIn("latest_discharge", stations[0])
        self.assertIn("record_count", stations[0])

    def test_recent_discharge_respects_limit(self):
        response = self.client.get("/api/discharge/recent?limit=5")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(len(response.json()), 5)

    def test_station_history_is_available(self):
        station = self.client.get("/api/stations").json()[0]["station"]
        response = self.client.get(
            f"/api/stations/{quote(station, safe='')}"
        )

        self.assertEqual(response.status_code, 200)
        self.assertGreater(len(response.json()), 0)
        self.assertIn("observation_time", response.json()[0])

    def test_rainfall_summary_reports_preliminary_grid_and_missing_data(self):
        response = self.client.get("/api/rainfall/summary")

        self.assertEqual(response.status_code, 200)
        summary = response.json()
        self.assertEqual(summary["unit"], "mm")
        self.assertEqual(
            summary["grid_dimensions"],
            {
                "days": 366,
                "latitude_points": 8,
                "longitude_points": 9,
            },
        )
        self.assertEqual(summary["valid_observations"], 25254)
        self.assertEqual(summary["missing_observations"], 1098)
        self.assertIn("Preliminary", summary["geographic_selection"]["description"])

    def test_daily_rainfall_contains_one_record_per_day(self):
        response = self.client.get("/api/rainfall/daily")

        self.assertEqual(response.status_code, 200)
        daily = response.json()
        self.assertEqual(len(daily), 366)
        self.assertEqual(daily[0]["date"], "2024-01-01")
        self.assertIn("maximum_rainfall_mm", daily[0])
        self.assertIn("missing_grid_cells", daily[0])

    def test_monthly_rainfall_contains_twelve_months(self):
        response = self.client.get("/api/rainfall/monthly")

        self.assertEqual(response.status_code, 200)
        monthly = response.json()
        self.assertEqual(len(monthly), 12)
        self.assertEqual(monthly[0]["month"], "2024-01")
        self.assertIn("average_daily_rainfall_mm", monthly[0])
        self.assertIn("peak_daily_average_rainfall_mm", monthly[0])

    # --- Flood trigger routes ---

    def test_flood_station_trigger_returns_200_with_correct_shape(self):
        station = self.client.get("/api/stations").json()[0]["station"]
        response = self.client.get(
            f"/api/triggers/flood/stations/{quote(station, safe='')}"
        )

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["hazard"], "FLOOD")
        self.assertIn(data["trigger_level"], ["NONE", "TRIGGER_1", "TRIGGER_2", "TRIGGER_3", "INSUFFICIENT_DATA"])
        self.assertIn("trigger_label", data)
        self.assertIn("color", data)
        self.assertIn("label", data)
        self.assertIn("reason_values", data)
        self.assertIn("missing_inputs", data)
        self.assertIn("computed_at", data)
        self.assertEqual(data["station_id"], station)
        self.assertIn("current_data", data)
        self.assertIn("model", data)
        self.assertIn("forecasts", data)

    def test_flood_station_trigger_unknown_station_returns_404(self):
        response = self.client.get("/api/triggers/flood/stations/UNKNOWN_STATION_XYZ")

        self.assertEqual(response.status_code, 404)

    # --- Drought trigger routes ---

    def test_drought_districts_summary_returns_200_with_correct_shape(self):
        response = self.client.get("/api/triggers/drought/districts")

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["hazard"], "DROUGHT")
        self.assertIn("label", data)
        self.assertIn("districts", data)
        self.assertIsInstance(data["districts"], list)
        self.assertGreater(len(data["districts"]), 0)
        district = data["districts"][0]
        self.assertIn("shape_id", district)
        self.assertIn("display_name", district)
        self.assertIn("source_name_2021", district)
        self.assertIn("trigger_level", district)
        self.assertIn(district["trigger_level"], ["NONE", "TRIGGER_1", "TRIGGER_2", "TRIGGER_3", "INSUFFICIENT_DATA"])
        self.assertIn("trigger_label", district)
        self.assertIn("color", district)
        self.assertIn("label", district)
        self.assertIn("reason_values", district)
        self.assertIn("missing_inputs", district)
        self.assertIn("computed_at", district)
        self.assertIn("centroid", district)
        self.assertIn("stations", district)
        self.assertIsInstance(district["stations"], list)

    def test_drought_areas_endpoint_returns_200_with_correct_shape(self):
        response = self.client.get("/api/triggers/drought/districts")
        data = response.json()
        shape_id = data["districts"][0]["shape_id"]

        area_response = self.client.get(f"/api/triggers/drought/areas/{quote(shape_id, safe='')}")

        self.assertEqual(area_response.status_code, 200)
        area = area_response.json()
        self.assertEqual(area["hazard"], "DROUGHT")
        self.assertIn("trigger_level", area)
        self.assertIn(area["trigger_level"], ["NONE", "TRIGGER_1", "TRIGGER_2", "TRIGGER_3", "INSUFFICIENT_DATA"])
        self.assertIn("shape_id", area)
        self.assertIn("display_name", area)
        self.assertIn("stations", area)

    def test_drought_areas_unknown_id_returns_404(self):
        response = self.client.get("/api/triggers/drought/areas/UNKNOWN_SHAPE_ID")

        self.assertEqual(response.status_code, 404)

    def test_drought_station_trigger_returns_200_with_correct_shape(self):
        station = self.client.get("/api/stations").json()[0]["station"]
        response = self.client.get(
            f"/api/triggers/drought/stations/{quote(station, safe='')}"
        )

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["hazard"], "DROUGHT")
        self.assertIn(data["trigger_level"], ["NONE", "TRIGGER_1", "TRIGGER_2", "TRIGGER_3", "INSUFFICIENT_DATA"])
        self.assertIn("trigger_label", data)
        self.assertIn("color", data)
        self.assertIn("label", data)
        self.assertIn("reason_values", data)
        self.assertIn("missing_inputs", data)
        self.assertIn("computed_at", data)
        self.assertEqual(data["station_id"], station)
        self.assertIn("district_shape_id", data)
        self.assertIn("district_display_name", data)
        self.assertIn("district_source_name_2021", data)
        self.assertIn("station_rainfall_method", data)
        self.assertIn("current_discharge_m3s", data)
        self.assertIn("seasonal_p10_m3s", data)
        self.assertIn("low_flow_history_years", data)

    def test_drought_station_trigger_unknown_station_returns_404(self):
        response = self.client.get("/api/triggers/drought/stations/UNKNOWN_STATION_XYZ")

        self.assertEqual(response.status_code, 404)

    def test_drought_station_trigger_insufficient_data_has_correct_shape(self):
        """Test that a station with insufficient data returns INSUFFICIENT_DATA with proper structure."""
        # Use a station that exists but may not have enough drought history
        stations = self.client.get("/api/stations").json()
        for station in stations[:5]:  # Check first few stations
            response = self.client.get(
                f"/api/triggers/drought/stations/{quote(station['station'], safe='')}"
            )
            self.assertEqual(response.status_code, 200)
            data = response.json()
            self.assertEqual(data["hazard"], "DROUGHT")
            # Should never invent values - either real trigger level or INSUFFICIENT_DATA
            self.assertIn(data["trigger_level"], ["NONE", "TRIGGER_1", "TRIGGER_2", "TRIGGER_3", "INSUFFICIENT_DATA"])
            if data["trigger_level"] == "INSUFFICIENT_DATA":
                # Should have missing_inputs explaining why
                self.assertIsInstance(data["missing_inputs"], list)
                self.assertGreater(len(data["missing_inputs"]), 0)
            # All required fields present
            self.assertIn("reason_values", data)
            self.assertIn("missing_inputs", data)
            self.assertIn("computed_at", data)

    def test_district_boundaries_returns_geojson_feature_collection(self):
        response = self.client.get("/api/districts")

        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["type"], "FeatureCollection")
        self.assertIn("features", data)
        self.assertIsInstance(data["features"], list)
        self.assertGreater(len(data["features"]), 0)
        feature = data["features"][0]
        self.assertEqual(feature["type"], "Feature")
        self.assertIn("properties", feature)
        self.assertIn("geometry", feature)
        props = feature["properties"]
        self.assertIn("shape_id", props)
        self.assertIn("display_name", props)
        self.assertIn("source_name_2021", props)
        self.assertIn("display_label", props)


if __name__ == "__main__":
    unittest.main()
