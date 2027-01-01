"""FPS touch mode: toggle (default OFF), left-half relative drag movement, right-half delta look, sensitivity 1-10, invert Y."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
JAVA = REPO / 'app/src/main/java/dev/peanuts/app'
TOUCH = REPO / 'app/src/main/java/dev/peanuts/touch'
TESTS = Path(__file__).resolve().parent


class TouchLookWiring(unittest.TestCase):
    def test_settings_and_defaults(self):
        cs = (TOUCH / 'ControllerSettings.java').read_text(encoding='utf-8')
        self.assertIn('FPS_TOUCH = false;', cs)
        self.assertIn('FPS_LOOK_SENS = 5;', cs)
        self.assertIn('FPS_INVERT_Y = false;', cs)
        for key in ('"fps_touch"', '"fps_look_sens"', '"fps_invert_y"'):
            self.assertIn(key, cs)

    def test_ui_wiring(self):
        tp = (JAVA / 'TouchPage.java').read_text(encoding='utf-8')
        self.assertIn('"FPS touch mode"', tp)
        self.assertIn('"Look sensitivity"', tp)
        self.assertIn('"Invert Y (FPS look)"', tp)
        sp = (JAVA / 'SidePanel.java').read_text(encoding='utf-8')
        self.assertIn('"FPS touch mode"', sp)
        self.assertIn('"Look sensitivity"', sp)
        self.assertIn('"Invert Y (FPS look)"', sp)


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class TouchLookJvm(unittest.TestCase):
    def test_move_look_decay_and_zones(self):
        with tempfile.TemporaryDirectory() as d:
            c = subprocess.run(
                ['javac', '-Xlint:all', '-Werror', '-encoding', 'UTF-8', '-d', d,
                 str(JAVA / 'StickFloat.java'), str(JAVA / 'TouchLook.java'), str(TESTS / 'TouchLookJvmTest.java')],
                capture_output=True, text=True)
            self.assertEqual(c.returncode, 0, c.stderr)
            r = subprocess.run(['java', '-cp', d, 'dev.peanuts.app.TouchLookJvmTest'], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(r.stdout.strip(), 'ok')


if __name__ == '__main__':
    unittest.main()
