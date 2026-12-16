import unittest
from pinyin_shutdown_witness import expected_shutdown, validate_shutdown


class ShutdownWitnessTest(unittest.TestCase):
    def test_real_order_and_exact_claims(self):
        for phase in ("candidate-off", "candidate-on"):
            log = (f"JEG_SEARCH_RELOAD PASS phase={phase} vanilla=1685\n"
                   f"JEG_SEARCH_SHUTDOWN_ENTERED phase={phase}\n"
                   f"JEG_SEARCH_SHUTDOWN_RETURNED phase={phase}\nStopping server\n"
                   f"JEG_SEARCH_SHUTDOWN_PENDING PASS phase={phase}\n")
            receipt = expected_shutdown(phase)
            validate_shutdown(phase, receipt, log)
            for key in receipt:
                for wrong in ({k: v for k, v in receipt.items() if k != key}, {**receipt, key: "wrong"}):
                    with self.subTest(key=key), self.assertRaises(RuntimeError):
                        validate_shutdown(phase, wrong, log)
            lines = log.splitlines()
            for line in lines:
                for replacement in ("", line + "\n" + line):
                    with self.subTest(line=line), self.assertRaises(RuntimeError):
                        validate_shutdown(phase, receipt, log.replace(line, replacement))
            with self.assertRaises(RuntimeError):
                validate_shutdown(phase, receipt, "\n".join(reversed(lines)))
            with self.assertRaises(RuntimeError):
                validate_shutdown(phase, receipt, log.replace(f"PASS phase={phase}", "FAIL phase=other"))

    def test_control_cannot_claim_shutdown_scan(self):
        receipt = expected_shutdown("control")
        validate_shutdown("control", receipt, "Stopping server")
        with self.assertRaises(RuntimeError):
            validate_shutdown("control", receipt, "JEG_SEARCH_SHUTDOWN_ENTERED phase=control")
        with self.assertRaises(RuntimeError):
            validate_shutdown("control", {**receipt, "pending_index": "true"}, "Stopping server")


if __name__ == "__main__":
    unittest.main()
