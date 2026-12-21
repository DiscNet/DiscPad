import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

from linux import receiver as dp


class AndroidReceiverTests(unittest.TestCase):
    def test_android_mapping(self):
        state=dp.State(buttons=1,
                       lx=-500,ly=400,rx=-300,ry=200,lt=255,rt=17)
        events=dp.changes(dp.NEUTRAL,state,analog_triggers=True,android=True)
        for axis,value in ((dp.ABS_X,-500),(dp.ABS_Y,400),(dp.ABS_Z,-300),
                           (dp.ABS_RZ,200),(dp.ABS_BRAKE,255),(dp.ABS_GAS,17)):
            self.assertIn((dp.EV_ABS,axis,value),events)
            self.assertIn((dp.EV_ABS,axis,0),dp.changes(state,dp.NEUTRAL,True,android=True))
        self.assertNotIn((dp.EV_ABS,dp.ABS_RX,-300),events)
        digital=dp.changes(dp.NEUTRAL,state,android=True)
        self.assertIn((dp.EV_ABS,dp.ABS_Z,-300),digital)
        self.assertIn((dp.EV_ABS,dp.ABS_RZ,200),digital)
        self.assertNotIn((dp.EV_ABS,dp.ABS_BRAKE,255),digital)
        self.assertIn((dp.EV_KEY,dp.BTN_TL2,1),events)

    def test_device_selection(self):
        with patch("os.access",side_effect=lambda path,mode:path=="/dev/input/uinput"):
            self.assertEqual(dp.uinput_path(),"/dev/input/uinput")
        self.assertEqual(dp.uinput_path("/custom/uinput"),"/custom/uinput")

    def test_termux_installer_lifecycle(self):
        repo=Path(__file__).resolve().parents[1]
        with tempfile.TemporaryDirectory() as temp:
            prefix=Path(temp)
            bin_dir=prefix/"bin"
            bin_dir.mkdir()
            pkg=bin_dir/"pkg"
            pkg.write_text("#!/bin/sh\nexit 1\n")
            pkg.chmod(0o755)
            env=dict(os.environ,PREFIX=str(prefix),PATH=str(bin_dir)+os.pathsep+os.environ["PATH"])
            subprocess.run(["bash",str(repo/"termux/install.sh")],env=env,check=True,capture_output=True)
            command=bin_dir/"discpad-receiver"
            self.assertTrue(command.is_file())
            out=subprocess.check_output([str(command),"--help"],env=env,text=True)
            self.assertIn("--android",out)
            self.assertIn("--dry-run",out)
            subprocess.run(["bash",str(repo/"termux/uninstall.sh")],env=env,check=True,capture_output=True)
            self.assertFalse(command.exists())
            self.assertFalse((prefix/"lib/discpad/receiver.py").exists())

    def test_missing_uinput_has_clear_android_error(self):
        result=subprocess.run([sys.executable,str(Path(dp.__file__)),"--android","--uinput",
                               "/nonexistent/discpad-uinput"],capture_output=True,text=True)
        self.assertEqual(result.returncode,1)
        self.assertIn("Bluetooth HID",result.stderr)
        self.assertIn("--dry-run",result.stderr)


if __name__=="__main__":
    unittest.main()
