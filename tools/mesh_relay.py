"""Private two-party byte relay. Run behind a network allowlist, never as an open service."""
import argparse
import asyncio


async def pump(reader, writer):
    while data := await asyncio.wait_for(reader.read(16384), 100):
        writer.write(data)
        await asyncio.wait_for(writer.drain(), 15)


class Relay:
    def __init__(self, limit=64, wait=90):
        self.pending = {}
        self.active = 0
        self.limit = limit
        self.wait = wait

    async def handle(self, reader, writer):
        if self.active >= self.limit:
            writer.close()
            return
        self.active += 1
        try:
            key = await asyncio.wait_for(reader.readexactly(32), 5)
            peer = self.pending.pop(key, None)
            if peer is None:
                future = asyncio.get_running_loop().create_future()
                self.pending[key] = (future, writer)
                try:
                    other = await asyncio.wait_for(future, self.wait)
                finally:
                    if self.pending.get(key, (None,))[0] is future:
                        del self.pending[key]
            else:
                future, other = peer
                if future.done() or other.is_closing():
                    return
                writer.write(b'\x01')
                other.write(b'\x01')
                future.set_result(writer)
            try:
                await pump(reader, other)
            finally:
                other.close()
        except (TimeoutError, OSError, asyncio.IncompleteReadError):
            pass
        finally:
            writer.close()
            self.active -= 1


async def serve(host, port):
    server = await asyncio.start_server(Relay().handle, host, port)
    async with server:
        await server.serve_forever()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--bind', default='127.0.0.1')
    parser.add_argument('--port', type=int, default=9443)
    args = parser.parse_args()
    asyncio.run(serve(args.bind, args.port))
