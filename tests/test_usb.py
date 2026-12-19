import subprocess
import unittest

from linux.receiver import UsbLink


class FakeAdb:
    def __init__(self):
        self.serial = "phone-1"
        self.authorized = True
        self.mappings = {}
        self.calls = []

    def __call__(self, argv, **kwargs):
        self.calls.append(argv)
        assert argv[:2] == ["adb", "-d"]
        args = argv[2:]
        if not self.authorized:
            return subprocess.CompletedProcess(argv, 1, "", "device unauthorized")
        if args == ["get-serialno"]:
            out = self.serial
        elif args == ["reverse", "--list"]:
            out = "\n".join(f"UsbFfs {a} {b}" for a,b in self.mappings.items())
        elif args[:2] == ["reverse", "--no-rebind"]:
            if args[2] in self.mappings:
                return subprocess.CompletedProcess(argv,1,"","already bound")
            self.mappings[args[2]] = args[3]
            out = ""
        elif args[:2] == ["reverse", "--remove"]:
            self.mappings.pop(args[2],None)
            out = ""
        else:
            raise AssertionError(args)
        return subprocess.CompletedProcess(argv,0,out,"")


class UsbTests(unittest.TestCase):
    def test_setup_reconnect_and_cleanup(self):
        adb=FakeAdb()
        link=UsbLink(27182,run=adb)
        link.ensure()
        self.assertEqual(adb.mappings,{"tcp:27182":"tcp:27182"})
        link.ensure()
        self.assertEqual(sum("--no-rebind" in a for a in adb.calls),1)
        adb.mappings.clear()  # unplug / reconnect loses the ADB mapping
        link.ensure()
        self.assertEqual(sum("--no-rebind" in a for a in adb.calls),2)
        link.close()
        self.assertEqual(adb.mappings,{})

    def test_preserves_existing_mapping(self):
        adb=FakeAdb()
        adb.mappings={"tcp:27182":"tcp:27182"}
        link=UsbLink(27182,run=adb)
        link.ensure()
        link.close()
        self.assertEqual(adb.mappings,{"tcp:27182":"tcp:27182"})

    def test_refuses_conflicting_mapping(self):
        adb=FakeAdb()
        adb.mappings={"tcp:27182":"tcp:8080"}
        link=UsbLink(27182,run=adb)
        with self.assertRaisesRegex(RuntimeError,"outro túnel"):
            link.ensure()
        self.assertEqual(adb.mappings,{"tcp:27182":"tcp:8080"})

    def test_unauthorized_and_device_change(self):
        adb=FakeAdb()
        link=UsbLink(27182,run=adb)
        adb.authorized=False
        with self.assertRaisesRegex(RuntimeError,"unauthorized"):
            link.ensure()
        adb.authorized=True
        link.ensure()
        adb.serial="phone-2"
        with self.assertRaisesRegex(RuntimeError,"original"):
            link.ensure()
        link.close()
        self.assertEqual(adb.mappings,{"tcp:27182":"tcp:27182"})


if __name__ == "__main__":
    unittest.main()
