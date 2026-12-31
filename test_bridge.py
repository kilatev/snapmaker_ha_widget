import io
import json
import unittest
from datetime import datetime, timezone
from unittest.mock import patch
import bridge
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

class RemainingCheck(unittest.TestCase):
    def test_reads_fresh_ha_minutes_only(self):
        now = 1798718000
        stats = {"state": "printing", "total_duration": 600}
        def response(value="45.0", age=2, unit="min", entity="sensor.u1_remaining"):
            return io.BytesIO(json.dumps({
                "entity_id": entity, "state": value,
                "attributes": {"unit_of_measurement": unit},
                "last_updated": datetime.fromtimestamp(now-age, timezone.utc).isoformat(),
            }).encode())
        with patch.multiple(bridge, HA="http://ha.local:8123", HA_TOKEN="test-token",
                            HA_REMAINING="sensor.u1_remaining"), patch("bridge.time.time", return_value=now), patch.object(bridge.http,"open") as get:
            get.return_value = response()
            self.assertEqual(bridge.remaining_minutes(stats), 45)
            request = get.call_args.args[0]
            self.assertEqual(request.full_url,"http://ha.local:8123/api/states/sensor.u1_remaining")
            self.assertEqual(request.get_method(), "GET")
            self.assertEqual(request.get_header("Authorization"), "Bearer test-token")
            for r in [response(age=121),response(value="unknown"),response(value="NaN"),response(value="-3"),response(unit="s"),response(entity="sensor.other")]:
                get.return_value=r
                self.assertIsNone(bridge.remaining_minutes(stats))
            get.return_value=response(age=20)
            self.assertIsNone(bridge.remaining_minutes({"state":"printing","total_duration":5}))
            get.side_effect=OSError("unavailable")
            self.assertIsNone(bridge.remaining_minutes(stats))
            self.assertIsNone(bridge.remaining_minutes({"state":"complete","total_duration":600}))
        with patch.multiple(bridge, HA="", HA_TOKEN="", HA_REMAINING=""):
            self.assertIsNone(bridge.remaining_minutes(stats))

    def test_status_uses_ha_eta_without_rewriting_progress(self):
        fake = {"status":{"print_stats":{"state":"printing","filename":"job.gcode","print_duration":3550,
                                         "total_duration":3600,"info":{"current_layer":16,"total_layer":91}},
                          "virtual_sdcard":{"progress":0.15},"display_status":{"progress":0.15}}}
        with patch("bridge.api",return_value=fake), patch("bridge.remaining_minutes",return_value=45), patch("bridge.inventory",return_value=[]):
            _,_,status=bridge.job(with_slots=True)
            self.assertEqual(status["remaining_minutes"],45)
            self.assertEqual(status["print_stats"]["print_duration"],3550)
            self.assertEqual(status["virtual_sdcard"]["progress"],0.15)
            self.assertNotIn("job.gcode",json.dumps(status))


if __name__ == "__main__":
    unittest.main()
