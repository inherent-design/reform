import copy
import unittest

from tools.native_platform_probe import preview_cancellation_match, preview_feedback_match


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
    samples["debounceBefore"].update(pending=True, rootNarration="Preview update pending…", issueCodes=[])
    samples["debounceAfter"].update(pending=False, quietMillis=250)
    samples["queuedBefore"].update(oldDone=False, queuedDone=False, inputBytes=590)
    samples["queuedAfter"].update(oldDone=False, queuedDone=True, queuedState="CANCELLED", inputBytes=590)
    samples["queuedDrained"].update(oldDone=True, oldState="CANCELLED", inputBytes=0, nativeBytes=0, sceneBytes=0)
    samples["enteredBefore"].update(attemptDone=False, inputBytes=589)
    samples["enteredAfter"].update(attemptDone=False, inputBytes=589)
    samples["terminal"].update(attemptDone=True, inputBytes=0, nativeBytes=0, sceneBytes=0)
    return dict(passed=True, prepares=5, sourceUnchanged=True, scopesRetired=True,
                inputBytes=0, nativeBytes=0, sceneBytes=0, cancellation=samples)


def observed_feedback():
    value = observed_cancellation()
    value["feedbackVersion"] = 2
    value["cancellation"]["debounceAfter"]["phase"] = "CANCELLED"
    rows = {}
    for name in ("pending", "terminal", "standalone"):
        standalone = name == "standalone"
        text = "Prepare a preview" if standalone else "No prepared preview."
        row = dict(frame=103, requestedAfterFrame=100, frameSequence=104,
                   paneTexts=[text], narration="Standalone preview " + text if standalone else "Actual cause")
        if standalone:
            row.update(hostPhase="IDLE", unexpectedSourceCalls=0, viewClosed=True, editorStillOpen=True)
        else:
            row.update(taskPhase="CANCELLED", hostPhase="STALE" if name == "pending" else "CANCELLED",
                       rootNarration="Preview preparation cancelled. Actual cause",
                       issues=[dict(code="preview.stale" if name == "pending" else "operation.cancelled",
                                    text="Actual cause")])
            if name == "pending":
                row["newDemandReset"] = True
        rows[name] = row
    value["feedback"] = rows
    return value


class NativePreviewCancellationTests(unittest.TestCase):
    def test_composed_and_standalone_feedback_packets_are_distinct(self):
        value = observed_feedback()
        self.assertTrue(preview_cancellation_match(value))
        self.assertTrue(preview_feedback_match(value))
        self.assertFalse(preview_feedback_match(observed_cancellation()))
        for name, row in value["feedback"].items():
            for field in row:
                broken = copy.deepcopy(value)
                del broken["feedback"][name][field]
                self.assertFalse(preview_feedback_match(broken), (name, field))

    def test_missing_acknowledgement_duplicate_cause_and_lost_default_feedback_fail(self):
        value = observed_feedback()
        value["cancellation"]["debounceAfter"]["phase"] = "STALE"
        self.assertFalse(preview_feedback_match(value))
        for name, field, wrong in (("pending", "paneTexts", ["Actual cause"]),
                                    ("terminal", "paneTexts", []),
                                    ("terminal", "narration", "Cause hidden"),
                                    ("terminal", "rootNarration", "Actual cause"),
                                    ("pending", "newDemandReset", False),
                                    ("pending", "frame", 100),
                                    ("pending", "frame", True),
                                    ("standalone", "paneTexts", ["No prepared preview."]),
                                    ("standalone", "unexpectedSourceCalls", 1),
                                    ("standalone", "viewClosed", False),
                                    ("standalone", "editorStillOpen", False)):
            value = observed_feedback()
            value["feedback"][name][field] = wrong
            self.assertFalse(preview_feedback_match(value), (name, field))

    def test_complete_observed_state_sequence_passes(self):
        self.assertTrue(preview_cancellation_match(observed_cancellation()))

    def test_pending_manual_prepare_guidance_and_stale_diagnostic_fail(self):
        for field, wrong in (("rootNarration", "Preview update pending… prepare it again"),
                             ("rootNarration", "Prepare it again"),
                             ("issueCodes", ["preview.stale"]),
                             ("issueCodes", [None])):
            value = observed_cancellation()
            value["cancellation"]["debounceBefore"][field] = wrong
            self.assertFalse(preview_cancellation_match(value), (field, wrong))
        value = observed_cancellation()
        value["cancellation"]["debounceBefore"]["issueCodes"] = ["preview.release_failed"]
        self.assertTrue(preview_cancellation_match(value))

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
