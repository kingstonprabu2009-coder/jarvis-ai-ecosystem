import sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parent))
import pipeline

def test_clean_removes_html_urls_and_collapses_whitespace():
    assert pipeline.clean("<p>Hello   world</p> https://example.com/a") == "Hello world"

def test_quality_rejects_tiny_and_accepts_long_unique_reference():
    assert not pipeline.quality("too short")
    text=" ".join("editing reference term number "+str(i) for i in range(30))
    assert pipeline.quality(text)

def test_digest_is_stable():
    assert pipeline.digest("JARVIS")==pipeline.digest("JARVIS")
    assert pipeline.digest("JARVIS")!=pipeline.digest("jarvis")
