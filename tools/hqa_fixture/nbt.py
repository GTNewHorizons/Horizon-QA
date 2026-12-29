"""Read the NBT forms written by Horizon-QA without importing a game or mod."""

import gzip
import math
import re
import struct
import zlib
from array import array
from decimal import Decimal


class InvalidData(ValueError):
    def __init__(self, location, message):
        super().__init__(message)
        self.location = location


class _Binary:
    def __init__(self, stream):
        self.stream = stream

    def fail(self, message):
        raise InvalidData(f"byte {self.stream.tell()}", message)

    def read(self, length):
        data = self.stream.read(length)
        if len(data) != length:
            self.fail("truncated binary NBT")
        return data

    def number(self, fmt):
        return struct.unpack(">" + fmt, self.read(struct.calcsize(">" + fmt)))[0]

    def string(self):
        # Java encodes UTF-16 code units separately, never a four-byte UTF-8 character.
        length = self.number("H")
        start = self.stream.tell()
        data = self.read(length)
        invalid = re.search(rb"[\xf0-\xff]", data)
        if invalid:
            raise InvalidData(f"byte {start + invalid.start()}", "invalid modified UTF-8 in NBT string")
        # Split on modified UTF-8 NULs so errors still point into the original bytes.
        parts = []
        for part in data.split(b"\xc0\x80"):
            try:
                parts.append(part.decode("utf-8", "surrogatepass"))
            except UnicodeDecodeError as exc:
                raise InvalidData(f"byte {start + exc.start}", "invalid modified UTF-8 in NBT string") from exc
            start += len(part) + 2
        return "\0".join(parts)

    def length(self):
        count = self.number("i")
        if count < 0:
            self.fail("negative NBT length")
        return count

    def tag(self, kind, depth=0):
        if kind in (9, 10) and depth > 512:
            self.fail("NBT list or compound exceeds the maximum depth of 512")
        if 1 <= kind <= 6:
            return self.number("bhiqfd"[kind - 1])
        if kind in (7, 11):
            # Byte and int arrays cannot contain stacks. Never allocate their declared length.
            length = self.length() * (1 if kind == 7 else 4)
            end = self.stream.tell() + length
            if self.stream.seek(end) != end:
                self.fail("truncated NBT array")
            return None
        if kind == 8:
            return self.string()
        if kind == 9:
            element = self.number("B")
            count = self.length()
            if element > 11 or (element == 0 and count):
                self.fail(f"invalid NBT list element type {element}")
            values = []
            for _ in range(count):
                values.append(self.tag(element, depth + 1))
            return values
        if kind == 10:
            compound = {}
            while child := self.number("B"):
                name = self.string()
                compound[name] = self.tag(child, depth + 1)
            return compound
        self.fail(f"invalid NBT tag type {kind}")

    def parse(self):
        if self.number("B") != 10:
            self.fail("expected an NBT root compound")
        self.string()  # root name
        root = self.tag(10)
        if self.stream.read(1):
            self.fail("trailing data after root compound")
        return root


def _read_binary(path):
    with path.open("rb") as source:
        # gzip.GzipFile skips the optional header CRC. zlib verifies it before the first byte.
        header = source.peek(4)
        if len(header) >= 4 and header[3] & 2:
            decoder = zlib.decompressobj(16 + zlib.MAX_WBITS)
            while chunk := source.read(8192):
                if decoder.decompress(chunk, 1) or decoder.eof:
                    break
            source.seek(0)
        with gzip.GzipFile(fileobj=source) as stream:
            return _Binary(stream).parse()


def _float32(token):
    # Java rounds the decimal directly to a float. Resolve ties introduced by Python's
    # intermediate double using the original token, before a tile coordinate is floored.
    number = float(token)
    neighbors = [math.nextafter(number, -math.inf), number, math.nextafter(number, math.inf)]
    lower, rounded, upper = array("f", neighbors)
    if lower != upper and (lower + upper) / 2 == number:
        exact = Decimal(token)
        if exact != number:
            return lower if exact < number else upper
    return rounded


def _scalar(value):
    # 1.7.10 stores booleans as bytes and out-of-range integers as strings.
    if (boolean := value.casefold()) in ("true", "false"):
        return int(boolean == "true")
    integer = re.fullmatch(r"([+-]?[0-9]+)([bBsSlL]?)", value)
    if integer:
        bits = {"b": 8, "s": 16, "": 32, "l": 64}[integer[2].lower()]
        limit = 1 << (bits - 1)
        # Ignore leading zeroes before applying Python's integer digit limit.
        digits = integer[1].lstrip("+-").lstrip("0") or "0"
        if len(digits) > 19:
            return value
        number = -int(digits) if value[0] == "-" else int(digits)
        return number if -limit <= number < limit else value
    # The 1.7.10 parser also recognizes a literal pipe as a double suffix.
    if re.fullmatch(r"[+-]?(?:[0-9]*\.)?[0-9]+[fFdD|]?", value):
        return _float32(value[:-1]) if value[-1] in "fF" else float(value.rstrip("dD|"))
    return value


# Java String.trim() treats only characters up to U+0020 as whitespace.
_TRIM = "".join(map(chr, range(33)))
# StructureNbt escapes quotes only. Even two backslashes before a quote leave it escaped.
_STRING = re.compile(r'".*?(?<!\\)"', re.DOTALL)
_BARE_VALUE = re.compile(r'[^"{}\[\],]+')
_SPACED_EMPTY = re.compile(r"\[\s+\]", re.ASCII)


class _Text:
    def __init__(self, text):
        self.text = text
        self.pos = 0

    def fail(self, message):
        prefix = self.text[:self.pos].replace("\r\n", "\n").replace("\r", "\n")
        line = prefix.count("\n") + 1
        column = len(prefix) - prefix.rfind("\n")
        raise InvalidData(f"line {line}, column {column}", message)

    def skip_space(self, *, after_string=False):
        while self.pos < len(self.text) and self.text[self.pos] in _TRIM:
            # After a closing quote, the game requires actual whitespace before the separator.
            if after_string and not self.text[self.pos].isspace():
                self.fail("unexpected control character after quoted SNBT string")
            self.pos += 1

    def accept(self, token):
        self.skip_space()
        if self.text.startswith(token, self.pos):
            self.pos += len(token)
            return True
        return False

    def expect(self, token):
        if not self.accept(token):
            self.fail(f"expected {token!r}")

    def key(self, depth):
        # Keys are raw text up to the colon, including spaces and literal quote marks.
        start = self.pos
        while self.pos < len(self.text) and self.text[self.pos] not in "{}[],:":
            if self.text[self.pos] == '"':
                quoted = _STRING.match(self.text, self.pos)
                if not quoted or self.text[self.pos - 1] == "\\" or ":" in quoted[0]:
                    self.fail("invalid quoted text in SNBT key")
                self.pos = quoted.end()
            else:
                self.pos += 1
        if not self.text.startswith(":", self.pos):
            self.fail("expected an SNBT key followed by ':'")
        name = self.text[start:self.pos].strip(_TRIM)
        if depth == 0 and name in ('"tiles"', '"entities"'):
            self.fail(f"the loader ignores quoted key {name}, use a bare key")
        self.pos += 1
        return name

    def tag(self, depth=0, *, list_element=False):
        if self.accept("{"):
            compound = {}
            # At the start of an entry even whitespace counts as a key in 1.7.10.
            while not self.text.startswith("}", self.pos):
                name = self.key(depth)
                if name in compound:
                    self.fail(f"duplicate SNBT key {name!r} would overwrite the previous entry")
                compound[name] = self.tag(depth + 1)
                if not self.accept(","):
                    break
            self.expect("}")
            return compound
        # "[ ]" is a string in 1.7.10, whereas "[]" is an empty list.
        if spaced := _SPACED_EMPTY.match(self.text, self.pos):
            self.pos = spaced.end()
            return spaced[0]
        if self.accept("["):
            values = []
            while not self.accept("]"):
                values.append(self.tag(depth + 1, list_element=True))
                if not self.accept(","):
                    self.expect("]")
                    break
            return values
        string = _STRING.match(self.text, self.pos)
        token = string or _BARE_VALUE.match(self.text, self.pos)
        if not token:
            self.fail("expected an SNBT value")
        if list_element and ":" in token[0]:
            self.pos += token[0].index(":")
            self.fail("Use unindexed SNBT lists. For a list value containing ':', re-export as binary NBT")
        self.pos = token.end()
        if string:
            self.skip_space(after_string=True)
            return string[0][1:-1].replace(r'\"', '"')
        return _scalar(token[0].rstrip(_TRIM))

    def parse(self):
        root = self.tag()
        if self.text[self.pos:].strip(_TRIM):
            self.fail("trailing data after root tag")
        if not isinstance(root, dict):
            raise InvalidData("$", "expected an SNBT root compound")
        return root


def _check_items(tag, version, location):
    if isinstance(tag, list):
        for i, value in enumerate(tag):
            _check_items(value, version, f"{location}[{i}]")
    if not isinstance(tag, dict):
        return
    numeric = (int, float)
    payload = all(isinstance(tag.get(key), numeric) for key in ("Count", "Damage"))
    native = any(isinstance(tag.get(key), numeric) for key in ("id", "idExt"))
    if "HorizonQAItemId" in tag:
        name = tag["HorizonQAItemId"]
        if not isinstance(name, str) or not name or not payload or native:
            raise InvalidData(location, "expected a portable item name, numeric Count and Damage, and no numeric ID")
    elif version == 1 and payload and native:
        raise InvalidData(location, "unsafe numeric ItemStack ID in format 1, re-export in the original pack")
    for key, value in tag.items():
        child = f"{location}.{key}" if key.isidentifier() else f"{location}[{key!r}]"
        _check_items(value, version, child)


def _placed_tile_key(key, size):
    # Placement looks up the literal x,y,z key, regardless of the fields inside the tile.
    parts = key.split(",")
    return len(parts) == 3 and all(
        re.fullmatch(r"0|[1-9][0-9]{0,9}", n) and int(n) < limit for n, limit in zip(parts, size)
    )


def _tile_coordinate(value):
    # NBTTagCompound.getInteger narrows longs to signed ints and floors floating-point tags.
    if isinstance(value, int):
        return (value + 2**31) % 2**32 - 2**31
    if math.isnan(value):
        return 0
    if not -(2**31) <= value < 2**31:
        return 2**31 - 1
    return math.floor(value)


def _check_tiles(tiles, location, size, version, skip):
    if isinstance(tiles, list):
        # StructureNbt indexes tiles by position before it decodes any ItemStacks.
        positions = {}
        for i, tile in enumerate(tiles):
            if not isinstance(tile, dict) or not all(isinstance(tile.get(k), (int, float)) for k in "xyz"):
                raise InvalidData(f"{location}[{i}]", "expected a tile with numeric x, y and z")
            pos = tuple(_tile_coordinate(tile[k]) for k in "xyz")
            if pos in positions:
                skip(f"{location}[{positions[pos]}] is replaced by {location}[{i}] at {list(pos)}")
            positions[pos] = i
        for pos, i in positions.items():
            if size and any(n < 0 or n >= limit for n, limit in zip(pos, size)):
                skip(f"{location}[{i}] has coordinates {list(pos)} outside size {size}")
            _check_items(tiles[i], version, f"{location}[{i}]")
    elif isinstance(tiles, dict):
        for key, tile in tiles.items():
            if not isinstance(tile, dict):
                raise InvalidData(f"{location}[{key!r}]", "expected a tile compound")
            if size and not _placed_tile_key(key, size):
                skip(f"Placement never looks up {location}[{key!r}] within size {size}")
        _check_items(tiles, version, location)
    else:
        raise InvalidData(location, "expected a list or compound of tiles")


def validate(path, kind, version, size=None, skipped=None):
    """Check StructureNbt's combined and legacy shapes and report unused data."""

    def skip(reason):
        if skipped is not None:
            skipped.append(f"{path}  {reason}")

    if path.name.endswith(".snbt"):
        # CR, LF and CRLF can be distinct parts of a key in a lossless export.
        root = _Text(path.read_bytes().decode("utf-8")).parse()
    else:
        try:
            root = _read_binary(path)
        except (gzip.BadGzipFile, EOFError, zlib.error) as exc:
            raise InvalidData("$", f"invalid gzip-compressed NBT: {exc}") from exc

    if kind == "tiles":
        return _check_tiles(root, "$", size, version, skip)

    if kind == "combined":
        for key in root:
            if key not in ("tiles", "entities"):
                skip(f"The loader ignores root key {key!r}")

    entities = root.get("entities", [])
    if not isinstance(entities, list) or not all(isinstance(entity, dict) for entity in entities):
        raise InvalidData("$.entities", "expected a list of entity compounds")
    for i, entity in enumerate(entities):
        if '"id"' in entity and "id" not in entity:
            skip(f'Placement ignores the quoted key "id" in $.entities[{i}]. Use a bare id key')
    if kind == "entities":
        _check_items(root, version, "$")
        return

    _check_tiles(root.get("tiles", []), "$.tiles", size, version, skip)
    _check_items(entities, version, "$.entities")
