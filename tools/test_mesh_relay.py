import asyncio
import unittest
from mesh_relay import Relay


class Rooms(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.relay = Relay(wait=2)
        self.server = await asyncio.start_server(self.relay.handle, '127.0.0.1', 0)
        self.addCleanup(self.server.close)

    async def peer(self, key):
        r, w = await asyncio.open_connection(*self.server.sockets[0].getsockname())
        self.addCleanup(w.close)
        w.write(key * 32)
        return r, w

    async def test_duplex_and_eof(self):
        a, b = await self.peer(b'a')
        c, d = await self.peer(b'a')
        b.write(b'hello')
        d.write(b'world')
        self.assertEqual(await asyncio.wait_for(a.readexactly(6), 2), b'\x01world')
        self.assertEqual(await asyncio.wait_for(c.readexactly(6), 2), b'\x01hello')
        b.close()
        self.assertEqual(await asyncio.wait_for(c.read(), 2), b'')

    async def test_isolation(self):
        self.relay.wait = 0.1
        a, b = await self.peer(b'a')
        c, d = await self.peer(b'b')
        self.assertEqual(await asyncio.wait_for(a.read(), 2), b'')
        self.assertEqual(await asyncio.wait_for(c.read(), 2), b'')
        self.assertFalse(self.relay.pending)

    async def test_capacity(self):
        self.relay.limit = 1
        a, b = await self.peer(b'a')
        c, d = await self.peer(b'a')
        try:
            self.assertEqual(await asyncio.wait_for(c.read(), 2), b'')
        except ConnectionResetError:
            pass


if __name__ == '__main__':
    unittest.main()
