"""Offline checks for the static GitHub Pages site. Run: python3 -m unittest discover -s tests"""
import hashlib
import re
import struct
import unittest
from functools import cache
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urljoin, urlsplit
from xml.etree import ElementTree


ROOT = Path(__file__).resolve().parents[1]
SITE = "https://updateit-co-jp.github.io/editroom-subclipse/"
PAIRS = {
    "": "en/",
    "install/": "en/install/",
    "prerelease/": "en/prerelease/",
    "updates/stable/": "en/update-sites/stable/",
    "updates/preview/": "en/update-sites/preview/",
}


class Document(HTMLParser):
    def __init__(self, source):
        super().__init__()
        self.tags, self.words = [], []
        self.feed(source)
        self.close()

    def handle_starttag(self, tag, attrs):
        self.tags.append((tag, dict(attrs)))

    def handle_data(self, value):
        if value.strip():
            self.words.append(value.strip())

    def attrs(self, tag):
        return [attrs for name, attrs in self.tags if name == tag]

    def ids(self):
        return [attrs["id"] for _, attrs in self.tags if "id" in attrs]

    def fingerprint(self):
        # Ignore pure layout/markup changes; include the description and accessibility labels.
        text = self.words + [a.get("content", "") for a in self.attrs("meta")
                             if a.get("name") == "description"]
        text += [a[k] for _, a in self.tags for k in ("aria-label", "alt") if a.get(k)]
        return hashlib.sha256(" ".join(" ".join(text).split()).encode()).hexdigest()


@cache
def document(route):
    return Document((ROOT / route / "index.html").read_text(encoding="utf-8"))


def resolve(route, link):
    return urljoin(SITE + route, link)


class EnglishPages(unittest.TestCase):
    def test_language_links(self):
        for ja, en in PAIRS.items():
            for route, lang, other, other_lang in ((ja, "ja", en, "en"), (en, "en", ja, "ja")):
                with self.subTest(route=route):
                    doc = document(route)
                    self.assertEqual(doc.attrs("html")[0]["lang"], lang)
                    self.assertEqual({a["hreflang"]: resolve(route, a["href"]) for a in
                                      doc.attrs("link") if a.get("rel") == "alternate"},
                                     {"ja": SITE + ja, "en": SITE + en})
                    self.assertEqual([(a.get("lang"), resolve(route, a["href"])) for a in
                                      doc.attrs("a") if a.get("hreflang") == other_lang],
                                     [(other_lang, SITE + other)])

    def test_translation_tracks_source(self):
        for ja, en in PAIRS.items():
            with self.subTest(route=en):
                src, dst = document(ja), document(en)
                html = (ROOT / en / "index.html").read_text(encoding="utf-8")
                reviewed = re.search(r"<!-- JA text reviewed: ([0-9a-f]{64}) -->", html)
                self.assertIsNotNone(reviewed, "Missing Japanese source fingerprint")
                self.assertEqual(src.fingerprint(), reviewed[1],
                                 f"Review {en} against {ja or '/'} and record {src.fingerprint()}")
                self.assertEqual(src.ids(), dst.ids())
                blocks = {"h1", "h2", "section", "tr", "li", "dl", "dt", "dd", "p"}
                self.assertEqual([t for t, _ in src.tags if t in blocks],
                                 [t for t, _ in dst.tags if t in blocks])
                self.assertNotRegex(" ".join(dst.words).replace("日本語", ""), r"[\u3040-\u30ff\u4e00-\u9fff]")
                def releases(doc):
                    return re.findall(r"v\d+\.\d+\.\d+(?:\.release|-dev\d+)", " ".join(doc.words))
                self.assertEqual(releases(src), releases(dst))
                def external(route, doc):
                    return sorted(resolve(route, a["href"]) for a in doc.attrs("a")
                                  if not resolve(route, a["href"]).startswith(SITE))
                self.assertEqual(external(ja, src), external(en, dst))

    def test_navigation_stays_in_english(self):
        for ja, en in PAIRS.items():
            with self.subTest(route=en):
                # Only the language switch leaves the English guides. The shared p2 URLs
                # are deliberately reachable both as links and as copyable text.
                ja_links = [resolve(ja, a["href"]) for a in document(ja).attrs("a")
                            if "hreflang" not in a]
                en_links = [resolve(en, a["href"]) for a in document(en).attrs("a")
                            if "hreflang" not in a]
                for link in ja_links:
                    page, hashmark, fragment = link.partition("#")
                    if page.startswith(SITE):
                        route = page[len(SITE):]
                        if route in PAIRS and (not route.startswith("updates/") or route == ja):
                            page = SITE + PAIRS[route]
                    self.assertIn(page + hashmark + fragment, en_links)

    def test_internal_links_and_assets(self):
        for route in [*PAIRS, *PAIRS.values()]:
            for tag, attrs in document(route).tags:
                for key in ("href", "src"):
                    if key not in attrs:
                        continue
                    link = attrs[key]
                    url = resolve(route, link)
                    with self.subTest(route=route, link=link):
                        if not url.startswith(SITE):
                            self.assertTrue(link.startswith("https://"), "escaped the project subpath")
                            continue
                        path = urlsplit(url[len(SITE):])
                        target = ROOT / unquote(path.path)
                        if target.is_dir():
                            target /= "index.html"
                        self.assertTrue(target.is_file(), target)
                        if path.fragment:
                            self.assertIn(unquote(path.fragment), document(str(target.parent.relative_to(ROOT))).ids())

    def test_language_specific_social_cards(self):
        for route, image in (("", "banner.png"), ("en/", "en/banner.png")):
            with self.subTest(route=route):
                meta = {a.get("property"): a.get("content") for a in document(route).attrs("meta")}
                self.assertEqual(meta["og:url"], SITE + route)
                self.assertEqual(meta["og:image"], SITE + image)
                png = (ROOT / image).read_bytes()
                self.assertEqual(png[:8], b"\x89PNG\r\n\x1a\n")
                self.assertEqual(png[12:16], b"IHDR")
                self.assertEqual(struct.unpack(">II", png[16:24]), (1280, 640))
        self.assertNotEqual((ROOT / "banner.png").read_bytes(), (ROOT / "en/banner.png").read_bytes())
        namespace = {"svg": "http://www.w3.org/2000/svg"}
        svg = ElementTree.parse(ROOT / "artwork/banner-en.svg").getroot()
        self.assertEqual(svg.find("svg:title", namespace).text, "editroom-subclipse | Keep using SVN in Eclipse")
        self.assertEqual([t.text for t in svg.findall("svg:text", namespace)],
                         ["editroom-subclipse", "Keep using SVN", "in Eclipse", "update it, Inc."])

    def test_p2_urls_are_not_translated(self):
        for channel, guide in (("stable", "install/"), ("preview", "prerelease/")):
            endpoint = f"updates/{channel}/"
            for route in (guide, PAIRS[guide], endpoint, PAIRS[endpoint]):
                self.assertIn(SITE + endpoint, document(route).words)
            for route in (guide, PAIRS[guide]):
                self.assertIn(SITE + endpoint, [resolve(route, a["href"]) for a in document(route).attrs("a")])
            for file in ("p2.index", "compositeArtifacts.xml", "compositeContent.xml"):
                self.assertTrue((ROOT / endpoint / file).is_file())


if __name__ == "__main__":
    unittest.main()
