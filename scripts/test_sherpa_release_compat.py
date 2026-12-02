"""Regression tests for Sherpa binding API compatibility."""
import unittest

from scripts.sherpa_release_compat import release_recognizer_if_supported


class RecognizerWithRelease:
    def __init__(self):
        self.released = False

    def release(self):
        self.released = True


class RecognizerWithoutRelease:
    pass


class ReleaseRecognizerCompatibilityTest(unittest.TestCase):
    def test_calls_release_when_binding_exposes_it(self):
        recognizer = RecognizerWithRelease()
        release_recognizer_if_supported(recognizer)
        self.assertTrue(recognizer.released)

    def test_succeeds_when_binding_has_no_release_method(self):
        release_recognizer_if_supported(RecognizerWithoutRelease())


if __name__ == "__main__":
    unittest.main()
