import unittest
from unittest.mock import patch
from xml.etree.ElementTree import Element

import smoke


def confirm(**attrs):
    return Element("node", {
        "class": "android.widget.Button", "text": "Confirm", "bounds": "[20,40][160,90]",
        "enabled": "false", "clickable": "true", **attrs,
    })


@patch("smoke.time.sleep", lambda _: None)
@patch("smoke.shell")
@patch("smoke.snapshot")
class ConfirmTest(unittest.TestCase):
    def test_requires_one_visible_button(self, snapshot, shell):
        for name, nodes in {
            "missing": [confirm(text="Stop")],
            "ambiguous": [confirm(), confirm()],
            "hidden": [confirm(**{"visible-to-user": "false"})],
            "zero area": [confirm(bounds="[20,40][20,90]")],
            "typed label": [confirm(**{"class": "android.widget.EditText"})],
        }.items():
            with self.subTest(name=name), self.assertRaises(AssertionError):
                snapshot.return_value = (0, nodes)
                smoke.button("Confirm", enabled=False)
        shell.assert_not_called()

    def test_checks_both_approval_states(self, snapshot, shell):
        for enabled in (True, False):
            with self.subTest(enabled=enabled):
                node = confirm(enabled=str(enabled).lower())
                snapshot.return_value = (0, [node])
                self.assertIs(smoke.button("Confirm", enabled=enabled), node)
                with self.assertRaises(AssertionError):
                    smoke.button("Confirm", enabled=not enabled)
        shell.assert_not_called()

    def test_scrolls_to_the_disabled_button(self, snapshot, shell):
        scroll = Element("node", scrollable="true", bounds="[0,0][360,700]")
        node = confirm()
        snapshot.side_effect = lambda: (0, [node] if shell.called else [scroll])
        self.assertIs(smoke.button("Confirm", enabled=False), node)
        shell.assert_called_once()
        self.assertEqual(shell.call_args.args[:2], ("input", "swipe"))
