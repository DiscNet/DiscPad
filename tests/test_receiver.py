import hmac
import socket
import threading
import time
import unittest

from linux import receiver as dp


class Recorder:
    def __init__(self):
        self.states = []

    def apply(self, state):
        self.states.append(state)


class ReceiverTests(unittest.TestCase):
    def setUp(self):
        self.pad = Recorder()
        self.key = "0123456789abcdef"
        server = socket.socket()
        server.bind(("127.0.0.1", 0))
        server.listen(1)
        self.server = server
        self.result = []
        self.errors = []
        def serve():
            try:
                conn, _ = server.accept()
                with conn:
                    self.result.append(dp.handle_client(conn, self.key, self.pad,
                                                        log=lambda _: None, idle_timeout=.23))
            except BaseException as error:
                self.errors.append(error)
        self.thread = threading.Thread(target=serve, daemon=True)
        self.thread.start()
        self.client = socket.create_connection(server.getsockname(), timeout=1)

    def tearDown(self):
        self.client.close()
        self.thread.join(2)
        self.server.close()
        self.assertFalse(self.thread.is_alive())
        self.assertEqual(self.errors, [])

    def authenticate(self, key=None):
        hello = dp.receive_exact(self.client, 20, 1)
        self.assertEqual(hello[:4], dp.MAGIC)
        self.client.sendall(hmac.digest((key or self.key).encode(), hello, "sha256"))
        return dp.receive_exact(self.client, 1, 1)

    def test_full_input_and_heartbeat(self):
        self.assertEqual(self.authenticate(), b"\x01")
        frame = dp.FRAME.pack((1 << 0) | (1 << 5) | (1 << 15), -1234, 32767, -20, 10, 255, 37)
        # Split first packet to ensure framing survives TCP fragmentation.
        self.client.sendall(frame[:3])
        self.client.sendall(frame[3:] + frame * 29)
        self.assertEqual(dp.receive_exact(self.client, 1, 1), b"\x02")
        self.client.close()
        self.thread.join(1)
        self.assertEqual(len(self.pad.states), 31)
        self.assertEqual(self.pad.states[0].lt, 255)
        self.assertEqual(self.pad.states[0].axes(), (-1234, 32767, -20, 10, 255, 37, 1, 0))
        self.assertEqual(self.pad.states[-1], dp.NEUTRAL)
        self.assertEqual(self.result, [True])

    def test_reject_wrong_key(self):
        self.assertEqual(self.authenticate("ffffffffffffffff"), b"\x00")
        self.thread.join(1)
        self.assertEqual(self.pad.states, [])
        self.assertEqual(self.result, [False])

    def test_watchdog_releases_stuck_buttons(self):
        self.assertEqual(self.authenticate(), b"\x01")
        self.client.sendall(dp.FRAME.pack(1, 500, 0, 0, 0, 255, 0))
        self.thread.join(1.2)
        self.assertEqual(self.pad.states[0].buttons, 1)
        self.assertEqual(self.pad.states[-1], dp.NEUTRAL)
        self.assertFalse(self.thread.is_alive())

    def test_partial_frame_timeout(self):
        self.assertEqual(self.authenticate(), b"\x01")
        self.client.sendall(dp.FRAME.pack(1, 100, 0, 0, 0, 0, 0))
        self.client.sendall(b"\x00")
        self.thread.join(1)
        self.assertEqual(self.pad.states[-1], dp.NEUTRAL)


class MappingTests(unittest.TestCase):
    def test_mapping_and_neutral_reset(self):
        state = dp.State(buttons=(1 << 0) | (1 << 14) | (1 << 12),
                         lx=123, lt=255)
        events = dp.changes(dp.NEUTRAL, state)
        self.assertIn((dp.EV_KEY, 0x130, 1), events)
        self.assertIn((dp.EV_ABS, dp.ABS_HAT0X, -1), events)
        self.assertIn((dp.EV_ABS, dp.ABS_HAT0Y, -1), events)
        self.assertIn((dp.EV_ABS, dp.ABS_Z, 255), events)
        self.assertEqual(events[-1], (dp.EV_SYN, 0, 0))
        reset = dp.changes(state, dp.NEUTRAL)
        self.assertIn((dp.EV_KEY, 0x130, 0), reset)
        self.assertIn((dp.EV_ABS, dp.ABS_X, 0), reset)
        self.assertEqual(dp.changes(state, state), [])

    def test_all_bits_and_axis_bounds(self):
        state = dp.State.decode(dp.FRAME.pack(0xffffffff, -32768, 32767, -1, 1, 0, 255))
        self.assertEqual(state.buttons, 0xffff)
        self.assertEqual(state.lx, -32767)
        self.assertEqual(state.axes()[-2:], (0, 0))
        self.assertEqual(dp.FRAME.size, 14)
        self.assertEqual(dp.INPUT_CONFIG.size, 1116)


if __name__ == "__main__":
    unittest.main()
