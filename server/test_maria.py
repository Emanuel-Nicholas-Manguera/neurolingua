import unittest
from unittest.mock import patch
import maria


class InterpreterTests(unittest.TestCase):
    def test_record_intent_needs_relevant_context(self):
        with patch.object(maria, "choice", return_value="score"):
            self.assertEqual("other", maria.classify("What is my basketball score?"))
            self.assertEqual("other", maria.classify("Give me a credit score"))
            self.assertEqual("score", maria.classify("Ano ang last score ko?"))

    def test_model_does_not_receive_the_visit_reference(self):
        with patch.object(maria, "choice", return_value="Tuesday") as model:
            self.assertEqual(maria.interpret("weekday", "Martes po ngayon."), "Tuesday")
            self.assertEqual(model.call_args.args[1], "Martes po ngayon.")
            self.assertNotIn("reference day", model.call_args.args[0])

    def test_alternatives_negation_and_unsupported_guess_need_review(self):
        for text in ("Lunes o Martes", "Martes o Mayo", "hindi Martes", "I don't know", "maybe Tuesday"):
            with self.subTest(text=text), patch.object(maria, "choice", return_value="Tuesday"):
                self.assertEqual(maria.interpret("weekday", text), "REVIEW")

    def test_month_and_year_are_checked_against_the_utterance(self):
        for item, text, output, expected in (
            ("month", "Ngayong Nobyembre", "November", "November"), ("month", "Enero", "March", "REVIEW"),
            ("year", "2026 po", "2026", "2026"), ("year", "2025 o 2026", "2025", "REVIEW"),
            ("year", "hello", "2026", "REVIEW")):
            with self.subTest(text=text), patch.object(maria, "choice", return_value=output):
                self.assertEqual(maria.interpret(item, text), expected)

    def test_trailing_alternative_cannot_be_scored_as_a_single_day(self):
        with patch.object(maria, "choice", return_value="Monday"):
            self.assertEqual("REVIEW", maria.interpret("weekday", "Lunes o."))
            self.assertEqual("Monday", maria.interpret("weekday", "Lunes po."))

    def test_filipino_year_words_supply_digits_from_the_utterance(self):
        spoken = "Dalawang libo at dalawampu't anim"
        with patch.object(maria, "choice", return_value="2026") as model:
            self.assertEqual(maria.interpret("year", spoken), "2026")
            self.assertEqual(model.call_args.args[1], spoken + " (2026)")
        with patch.object(maria, "choice", return_value="2019"):
            self.assertEqual(maria.interpret("year", spoken), "REVIEW")


if __name__ == "__main__":
    unittest.main()
