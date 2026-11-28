import copy
import unittest

from tools.native_platform_probe import preview_cancellation_match


def observed_cancellation():
    names = ("idle", "ready", "debounceBefore", "debounceAfter", "queuedBefore",
             "queuedAfter", "queuedDrained", "enteredBefore", "enteredAfter", "terminal")
    samples = {name: dict(prepares=count, cancelActive=name in (
        "debounceBefore", "queuedBefore", "enteredBefore"))
        for name, count in zip(names, (0, 1, 1, 1, 3, 3, 3, 5, 5, 5))}
    for name, phase in dict(idle="IDLE", ready="READY", debounceBefore="DEBOUNCING",
                            queuedBefore="QUEUED", enteredBefore="PREPARING",
                            enteredAfter="CANCELLING", terminal="CANCELLED").items():
        samples[name]["phase"] = phase
    samples["debounceBefore"].update(pending=True)
    samples["debounceAfter"].update(pending=False, quietMillis=250)
    samples["queuedBefore"].update(oldDone=False, queuedDone=False, inputBytes=590)
    samples["queuedAfter"].update(oldDone=False, queuedDone=True, queuedState="CANCELLED", inputBytes=590)
    samples["queuedDrained"].update(oldDone=True, oldState="CANCELLED", inputBytes=0, nativeBytes=0, sceneBytes=0)
    samples["enteredBefore"].update(attemptDone=False, inputBytes=589)
    samples["enteredAfter"].update(attemptDone=False, inputBytes=589)
    samples["terminal"].update(attemptDone=True, inputBytes=0, nativeBytes=0, sceneBytes=0)
    return dict(passed=True, prepares=5, sourceUnchanged=True, scopesRetired=True,
                inputBytes=0, nativeBytes=0, sceneBytes=0, cancellation=samples)


class NativePreviewCancellationTests(unittest.TestCase):
    def test_complete_observed_state_sequence_passes(self):
        self.assertTrue(preview_cancellation_match(observed_cancellation()))

    def test_missing_or_bool_counts_do_not_prove_completion(self):
        for field in observed_cancellation():
            value = observed_cancellation()
            del value[field]
            self.assertFalse(preview_cancellation_match(value), field)
        for name, row in observed_cancellation()["cancellation"].items():
            for field in row:
                value = observed_cancellation()
                del value["cancellation"][name][field]
                self.assertFalse(preview_cancellation_match(value), (name, field))
        value = observed_cancellation()
        value["cancellation"]["idle"]["prepares"] = False
        self.assertFalse(preview_cancellation_match(value))

    def test_stale_acknowledgement_early_refund_and_idle_cancel_fail(self):
        cases = (("queuedAfter", "queuedState", "STALE"),
                 ("queuedAfter", "inputBytes", 0),
                 ("enteredAfter", "inputBytes", 0),
                 ("enteredAfter", "attemptDone", True),
                 ("idle", "cancelActive", True),
                 ("ready", "cancelActive", True),
                 ("terminal", "cancelActive", True),
                 ("debounceAfter", "quietMillis", 1),
                 ("queuedAfter", "prepares", 4))
        for name, field, wrong in cases:
            value = copy.deepcopy(observed_cancellation())
            value["cancellation"][name][field] = wrong
            self.assertFalse(preview_cancellation_match(value), (name, field))
