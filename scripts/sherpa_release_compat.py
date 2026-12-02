"""Compatibility helpers for optional Sherpa Python binding methods."""


def release_recognizer_if_supported(recognizer: object) -> None:
    """Release native Sherpa resources when this binding exposes the method."""
    if hasattr(recognizer, "release"):
        recognizer.release()
