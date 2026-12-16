"""Strict acceptance of the disposable in-flight provider stop handshake."""


def expected_shutdown(phase: str) -> dict[str, str]:
    receipt = {"status": "PASS", "phase": phase, "server_stopping": "true"}
    if phase != "control":
        receipt.update(pending_index="true", provider_after_arm="1", provider_owner="true",
                       stop_enqueued="true", callback_returned="true")
    return receipt


def validate_shutdown(phase: str, receipt: dict[str, str], log: str) -> None:
    if receipt != expected_shutdown(phase):
        raise RuntimeError("Incomplete native lifecycle or pending shutdown scan evidence")
    prefixes = ("JEG_SEARCH_RELOAD ", "JEG_SEARCH_SHUTDOWN_ENTERED ", "JEG_SEARCH_SHUTDOWN_RETURNED ",
                "JEG_SEARCH_SHUTDOWN_PENDING ")
    if phase == "control":
        if any(prefix in log for prefix in prefixes):
            raise RuntimeError("Released startup control must not claim a pending scan")
        return
    markers = (f"JEG_SEARCH_RELOAD PASS phase={phase} vanilla=",
               f"JEG_SEARCH_SHUTDOWN_ENTERED phase={phase}",
               f"JEG_SEARCH_SHUTDOWN_RETURNED phase={phase}",
               f"JEG_SEARCH_SHUTDOWN_PENDING PASS phase={phase}")
    if any(log.count(prefix) != 1 or log.count(marker) != 1
           for prefix, marker in zip(prefixes, markers)):
        raise RuntimeError("Missing or inconsistent pending shutdown scan markers")
    if log.count("Stopping server") != 1:
        raise RuntimeError("Missing or inconsistent actual server stop")
    if not (log.index(markers[0]) < log.index(markers[1]) < log.index(markers[2])
            < log.index("Stopping server") < log.index(markers[3])):
        raise RuntimeError("Pending provider scan and shutdown markers are out of order")
