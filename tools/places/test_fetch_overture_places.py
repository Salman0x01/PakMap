"""Unit tests for the Overture -> PakMap category mapping.

Run:  python -I tools/places/test_fetch_overture_places.py   (no duckdb or network needed)
"""
import importlib.util
import pathlib
import unittest

_spec = importlib.util.spec_from_file_location(
    "fetch_overture_places", pathlib.Path(__file__).with_name("fetch_overture_places.py"))
places = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(places)


class ClassifyTest(unittest.TestCase):

    def cat(self, *hierarchy):
        return places.classify(list(hierarchy))[0]

    def test_most_specific_term_wins(self):
        self.assertEqual("pharmacy", self.cat("shopping", "specialty_store", "pharmacy_and_drug_store", "pharmacy"))
        self.assertEqual("fast_food", self.cat("food_and_drink", "casual_eatery", "fast_food_restaurant"))
        self.assertEqual("bakery", self.cat("food_and_drink", "casual_eatery", "bakery"))
        self.assertEqual("tyres", self.cat("travel_and_transportation", "vehicle_service", "automotive_service",
                                           "automotive_repair", "tire_dealer_and_repair"))

    def test_place_filter_categories(self):
        self.assertEqual("fuel", self.cat("travel_and_transportation", "fueling_station", "gas_station"))
        self.assertEqual("restaurant", self.cat("food_and_drink", "restaurant", "asian_restaurant", "pakistani_restaurant"))
        self.assertEqual("hotel", self.cat("lodging", "hotel"))
        self.assertEqual("clinic", self.cat("health_care", "outpatient_care_facility", "dental_clinic"))
        self.assertEqual("bank", self.cat("services_and_business", "financial_service", "bank_or_credit_union"))
        self.assertEqual("atm", self.cat("services_and_business", "financial_service", "atm"))
        self.assertEqual("police", self.cat("community_and_government", "public_safety_service", "police_station"))
        self.assertEqual("mosque", self.cat("cultural_and_historic", "place_of_worship", "muslim_place_of_worship"))
        self.assertEqual("mall", self.cat("shopping", "shopping_mall"))
        self.assertEqual("convenience", self.cat("shopping", "food_and_beverage_store", "grocery_store"))
        self.assertEqual("car_parts", self.cat("shopping", "specialty_store", "vehicle_parts_store", "auto_parts_store"))

    def test_retail_falls_into_shop(self):
        self.assertEqual("shop", self.cat("shopping", "fashion_and_apparel_store", "clothing_store"))
        self.assertEqual("shop", self.cat("shopping", "specialty_store", "electronics_store", "mobile_phone_store"))
        self.assertEqual("shop", self.cat("shopping"))

    def test_unmapped_keeps_overture_category_and_detail(self):
        self.assertEqual(("real_estate_service", "real estate agent"),
                         places.classify(["services_and_business", "real_estate_service", "real_estate_agent"],
                                         "real_estate_service"))
        self.assertEqual(("mobile phone store", ), places.classify(
            ["shopping", "specialty_store", "electronics_store", "mobile_phone_store"])[1:])

    def test_missing_category(self):
        self.assertEqual((None, None), places.classify(None, None, None))
        self.assertEqual("gym", places.classify(None, "gym")[0])

    def test_to_row(self):
        row = places.to_row("  Chen  One\n", ["shopping", "fashion_and_apparel_store"], None, None,
                            "Peshawar", None, 34.01234567, 71.5, 0.87654)
        self.assertEqual(("Chen One", "shop", "fashion and apparel store", "poi", "Peshawar", "",
                          34.012346, 71.5, 0.877), row)
        self.assertEqual(len(places.COLUMNS), len(row))
        self.assertIsNone(places.to_row(" ", ["shopping"], None, None, None, None, 34, 71, 0.9))
        self.assertIsNone(places.to_row("X", None, None, None, None, None, 34, 71, 0.9))


if __name__ == "__main__":
    unittest.main()
