import unittest
from bridge import spool_slots

def spool(i, grams, color="0078BF", brand="Snapmaker", archived=False):
    return {"id": i, "remaining_weight": grams, "archived": archived,
            "filament": {"material": "PLA", "color_hex": color, "vendor": {"name": brand}}}

class SpoolCheck(unittest.TestCase):
    def test_exact_loaded_matches_only(self):
        config = {"filament_exist": [True, True, True, False],
                  "filament_vendor": ["Snapmaker", "Generic", "Snapmaker", "Snapmaker"],
                  "filament_type": ["PLA"] * 4,
                  "filament_color_rgba": ["0078BFFF", "F55A7CFF", "FC6371FF", "0078BFFF"]}
        self.assertEqual(spool_slots(config, [spool(1, 177.72), spool(2, 539.32, "FC6371"),
                                               spool(3, 300, "F55A7C"), spool(4, 500, archived=True)]),
                         [{"loaded": True, "color": "0078BF", "grams": 178},
                          {"loaded": True, "color": "F55A7C"},
                          {"loaded": True, "color": "FC6371", "grams": 539}, {"loaded": False}])
        self.assertNotIn("grams", spool_slots(config, [spool(1, 178), spool(2, 180)])[0])
        config["filament_exist"][3] = True
        slots = spool_slots(config, [spool(1, 178)])
        self.assertNotIn("grams", slots[0])
        self.assertNotIn("grams", slots[3])
        self.assertEqual(spool_slots({}, []), [{"loaded": None}] * 4)

if __name__ == "__main__":
    unittest.main()
