"""Tests for the clip generator's text (no Piper or audio libraries needed)."""
import unittest

import make_voice_clips as m


class WordsTest(unittest.TestCase):
    def test_numbers(self):
        self.assertEqual(m.words(10), "ten")
        self.assertEqual(m.words(15), "fifteen")
        self.assertEqual(m.words(70), "seventy")
        self.assertEqual(m.words(45), "forty-five")
        self.assertEqual(m.words(100), "one hundred")
        self.assertEqual(m.words(125), "one hundred twenty-five")

    def test_every_limit_has_a_phrase(self):
        p = m.phrases()
        self.assertEqual(len(p), 31)
        self.assertEqual(p["speed_limit_80"], "Speed limit eighty. Slow down!")


if __name__ == "__main__":
    unittest.main()
