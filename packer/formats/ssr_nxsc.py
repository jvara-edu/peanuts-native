# Chunked-zlib .nx shader caches holding uncompressed DNBC NVN shader records (BioShock 2 Remastered:
# startupshadercache.nx, shadercache.nx). Header: u32 version (0x1c), u32 chunk_count, then chunk_count
# chunks of {u32 compressed_size, u32 uncompressed_size, zlib_stream}. Decompressed chunks are streamed
# through a small sliding window so large caches (~168 MiB inflated) stay within phone memory limits.
# A reader of shader_split.py: shader_readers.py has the contract and the order.
import struct, zlib

MAGICS = ((0, b'\x1c\x00\x00\x00'),)
JOB = None

_MAX_CHUNKS = 1_000_000
_MAX_CHUNK_RAW = 16 << 20   # 16 MiB safety cap per uncompressed chunk
_MAX_DNBC_SPAN = 4 << 20    # 4 MiB safety cap for a single DNBC record


def takes(ss, path, rel, head, args):
    if not rel.lower().endswith('.nx') or len(head) < 16 or head[:4] != b'\x1c\x00\x00\x00':
        return False
    cnt, csz, usz = struct.unpack_from('<3I', head, 4)
    return 1 <= cnt <= _MAX_CHUNKS and 2 <= csz <= _MAX_CHUNK_RAW and 1 <= usz <= _MAX_CHUNK_RAW


def _drain_dnbc(ss, buf, stream_off, label, out, final=False):
    """Extract complete DNBC records from buf, returning (remaining_buf, new_stream_off)."""
    magic = ss.DNBC_MAGIC
    pos, n = 0, len(buf)
    while True:
        o = buf.find(magic, pos)
        if o < 0:
            if final or n <= 3:
                return (bytearray(), stream_off + n) if final else (buf, stream_off)
            keep = 3
            return bytearray(buf[n - keep:]), stream_off + (n - keep)
        if o + 0x20 > n:
            if final:
                return bytearray(), stream_off + n
            return bytearray(buf[o:]), stream_off + o
        ver, csz, coff, ctlsz, ctloff, xsz, xoff = struct.unpack_from('<7I', buf, o + 4)
        if (ver == 1 and csz >= 0x40 and 0x760 <= ctlsz <= 0x10000
                and coff <= _MAX_DNBC_SPAN and ctloff <= _MAX_DNBC_SPAN
                and xoff <= _MAX_DNBC_SPAN and xsz <= _MAX_DNBC_SPAN):
            need = max(o + 0x20 + coff + csz, o + 0x20 + ctloff + ctlsz, o + 0x20 + xoff + xsz)
            if need > n:
                if final:
                    pos = o + 4
                    continue
                return bytearray(buf[o:]), stream_off + o
            ss._ue3_dnbc_extract(bytes(buf[o:need]), label, stream_off + o, out)
            pos = max(o + 4, o + 0x20 + xoff + xsz)
        else:
            pos = o + 4


def stream_chunks(ss, f, label, out):
    """Stream and validate a version-0x1c chunked-zlib .nx cache from file object f.
    Returns True if f was a valid chunked-zlib container, or False if it was not."""
    hdr = f.read(8)
    if len(hdr) < 8:
        return False
    ver, cnt = struct.unpack('<2I', hdr)
    if ver != 0x1c or not (1 <= cnt <= _MAX_CHUNKS):
        return False
    buf = bytearray()
    stream_off = 0
    for _ in range(cnt):
        ch = f.read(8)
        if len(ch) < 8:
            return False
        csz, usz = struct.unpack('<2I', ch)
        if not (2 <= csz <= _MAX_CHUNK_RAW and 1 <= usz <= _MAX_CHUNK_RAW):
            return False
        comp = f.read(csz)
        if len(comp) != csz:
            return False
        try:
            raw = zlib.decompress(comp)
        except zlib.error:
            return False
        if len(raw) != usz:
            return False
        buf.extend(raw)
        buf, stream_off = _drain_dnbc(ss, buf, stream_off, label, out, final=False)
    if f.read(1):
        return False
    _drain_dnbc(ss, buf, stream_off, label, out, final=True)
    return True


def scan(ss, path, rel, head, args, found, trees):
    local = ss.Shaders()
    with ss.open(path, 'rb') as f:
        if not stream_chunks(ss, f, '/' + rel, local):
            return None
    if len(found):
        local.uniq.update(found.uniq if hasattr(found, 'uniq') else ss.uniq_keys(found))
    return rel, local.uniq, ss.var_pairs(local), trees
