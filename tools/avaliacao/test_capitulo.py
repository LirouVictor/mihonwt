import unittest

import numpy as np

import capitulo


class ComparisonTest(unittest.TestCase):
    def test_one_to_one_and_unmatched_boxes(self):
        boxes = [(0, 0, 10, 10), (1, 1, 9, 9)]
        blocks = [(50, 50, 60, 60), (0, 0, 10, 10)]
        self.assertEqual(list(capitulo.pairs(boxes, blocks)), [(0, 1, 1.0), (1, None, None), (None, 0, None)])

    def test_numeric_order(self):
        self.assertEqual(sorted(["10.jpg", "2.jpg"], key=capitulo.natural), ["2.jpg", "10.jpg"])

    def test_text(self):
        self.assertEqual(capitulo.normalized("TAKA-\nKURA!!"), "takakura")
        self.assertNotEqual(capitulo.normalized("YOKAI"), capitulo.normalized("YOKA"))

    def test_spreadsheet_formula(self):
        self.assertEqual(capitulo.csv_cell(" =1"), "' =1")
        self.assertEqual(capitulo.csv_cell(1), 1)

    def test_ascon_filters_bubbles_and_weak_text(self):
        rows = np.array([
            [5, 5, 10, 10, .9, .8, .1, .1],
            [5, 5, 10, 10, .9, .1, .8, .1],
            [5, 5, 10, 10, .5, .1, .6, .1],
        ], dtype="float32")
        self.assertEqual(list(capitulo.ascon_boxes(rows, 2)), [(0, 0, 20, 20)])

    def test_ascon_suppression_is_per_class(self):
        rows = np.array([
            [5, 5, 10, 10, .6, 0, .9, 0],
            [6, 5, 10, 10, .9, 0, .9, 0],
            [6, 5, 10, 10, .9, 0, 0, .9],
            [50, 5, 10, 10, .9, 0, .9, 0],
        ], dtype="float32")
        self.assertEqual([box[0] for box in capitulo.ascon_boxes(rows, 1)], [1, 45, 1])
