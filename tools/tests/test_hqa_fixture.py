import gzip
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
import zlib
from pathlib import Path

from tools.hqa_fixture import inspect_fixture


ROOT = Path(__file__).resolve().parents[2]
EXAMPLES = ROOT / "examples/src/main/resources/assets/horizonqaexamples/horizonqastructures"
RESOURCES = ROOT / "src/test/resources/assets/horizonqatest/horizonqastructures"

# A named list of one entity compound, valid as combined data or legacy entity data.
ENTITIES = b"\x0a\x00\x00\x09\x00\x08entities\x0a\x00\x00\x00\x01\x08\x00\x02id\x00\x07Chicken\x00\x00"


def snapshot(directory):
    return {f.name: (f.stat().st_mtime_ns, f.read_bytes()) for f in directory.iterdir() if f.is_file()}


class FixtureTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = Path(temp.name)
        self.file = self.directory / "my fixture.v2.json"
        shutil.copyfile(EXAMPLES / "single_stone.json", self.file)

    def cli(self, command, path, *options, expected=0, encoding="utf-8", **environment):
        result = subprocess.run(
            [sys.executable, "-m", "tools.hqa_fixture", command, str(path), *options],
            cwd=ROOT, capture_output=True, text=True, encoding=encoding,
            env={**os.environ, "PYTHONIOENCODING": encoding, **environment},
        )
        self.assertEqual(expected, result.returncode, result.stderr + result.stdout)
        self.assertEqual("", result.stderr)
        return result.stdout

    def test_command_wins_over_installed_tools_package(self):
        package = self.directory / "tools"
        package.mkdir()
        (package / "__init__.py").write_text("")
        self.assertIn("Valid offline", self.cli("validate", self.file, PYTHONPATH=str(self.directory)))

    def test_help_shows_the_runnable_module(self):
        self.assertIn("python3 -m tools.hqa_fixture", self.cli("inspect", self.file, "--help"))

    def test_examples_are_read_only(self):
        before = snapshot(EXAMPLES)
        for path in EXAMPLES.glob("*.json"):
            with self.subTest(path=path):
                result = inspect_fixture(path)
                self.assertTrue(result["valid"], result)
        plain = inspect_fixture(EXAMPLES / "single_stone.json")
        self.assertEqual([], plain["dataFiles"])
        chicken = inspect_fixture(EXAMPLES / "chicken.json")
        self.assertEqual([str(EXAMPLES / "chicken.snbt")], chicken["dataFiles"])
        self.assertEqual(before, snapshot(EXAMPLES))

    def test_furnace_text_and_json(self):
        path = EXAMPLES / "ebf.json"
        text = self.cli("inspect", path)
        for field in ("3 × 4 × 3", "gregtech:gt.blockmachines", "controller", "[1, 0, 0]",
                      "ebf_tiles.nbt", "Unverified", "registry", "Machine formation"):
            self.assertIn(field, text)
        result = json.loads(self.cli("validate", path, "--json"))
        self.assertEqual(1, result["schemaVersion"])
        self.assertEqual(0, result["exitCode"])
        self.assertEqual([3, 4, 3], result["size"])
        self.assertEqual([1, 0, 0], result["labels"]["controller"])
        self.assertEqual("gregtech:gt.blockcasings5", result["palette"]["A"]["name"])
        self.assertEqual([str(EXAMPLES / "ebf_tiles.nbt")], result["dataFiles"])
        self.assertEqual([], result["errors"])
        self.assertTrue(result["unverified"])

    def test_legacy_pair_or_either_file_alone(self):
        shutil.copyfile(EXAMPLES / "ebf.json", self.file)
        tiles = self.directory / "my fixture.v2_tiles.nbt"
        entities = self.directory / "my fixture.v2_entities.nbt"
        entities.write_bytes(gzip.compress(ENTITIES))
        result = inspect_fixture(self.file)
        self.assertTrue(result["valid"], result)
        self.assertEqual([str(entities)], result["dataFiles"])
        shutil.copyfile(EXAMPLES / "ebf_tiles.nbt", tiles)
        before = snapshot(self.directory)
        result = json.loads(self.cli("inspect", self.file, "--json"))
        self.assertEqual([str(tiles), str(entities)], result["dataFiles"])
        self.assertEqual(before, snapshot(self.directory))
        entities.write_bytes(b"bad")
        error = inspect_fixture(self.file)["errors"][0]
        self.assertEqual(str(entities), error["file"])

    def test_precedence_and_no_fallback_after_parse_errors(self):
        text = self.file.with_suffix(".snbt")
        binary = self.file.with_suffix(".nbt")
        (self.directory / "my fixture.v2_tiles.nbt").write_bytes(b"bad legacy data")
        binary.write_bytes(gzip.compress(ENTITIES))
        self.assertEqual([str(binary)], json.loads(self.cli("validate", self.file, "--json"))["dataFiles"])
        text.write_text('{tiles: [], entities: [{id: "Chicken"}]}')
        self.assertEqual([str(text)], json.loads(self.cli("inspect", self.file, "--json"))["dataFiles"])
        text.write_text("{tiles: [")
        before = snapshot(self.directory)
        result = json.loads(self.cli("validate", self.file, "--json", expected=2))
        self.assertEqual([str(text)], result["dataFiles"])
        self.assertEqual(str(text), result["errors"][0]["file"])
        self.assertIn("line 1", result["errors"][0]["location"])
        self.assertEqual(before, snapshot(self.directory))
        binary.write_bytes(gzip.compress(ENTITIES[:-1]))
        text.write_text("{}")
        self.assertTrue(inspect_fixture(self.file)["valid"])
        text.unlink()
        self.assertIn("truncated", self.cli("inspect", self.file, expected=2))

    def test_dots_only_template_name_keeps_sidecar_precedence(self):
        layout = self.directory / "....json"
        shutil.copyfile(self.file, layout)
        binary = self.directory / "....nbt"
        binary.write_bytes(gzip.compress(ENTITIES))
        self.assertEqual([str(binary)], inspect_fixture(layout)["dataFiles"])
        text = self.directory / "....snbt"
        text.write_text("{tiles: [")
        report = inspect_fixture(layout)
        self.assertEqual([str(text)], report["dataFiles"])
        self.assertIn("line 1", report["errors"][0]["location"])
        text.write_text("{}")
        self.assertTrue(inspect_fixture(layout)["valid"])

    @unittest.skipUnless("PC_NAME_MAX" in getattr(os, "pathconf_names", {}), "requires a filename limit")
    def test_layout_can_fit_when_optional_entity_filename_is_too_long(self):
        limit = os.pathconf(self.directory, "PC_NAME_MAX")
        if not 14 <= limit <= 1024:
            self.skipTest("no practical filename limit")
        stem = "n" * (limit - len("_entities.nbt") + 1)
        layout = self.directory / (stem + ".json")
        shutil.copyfile(self.file, layout)
        self.assertTrue(inspect_fixture(layout)["valid"])
        tiles = self.directory / (stem + "_tiles.nbt")
        tiles.write_bytes(gzip.compress(b"\x0a\0\0\0"))
        report = inspect_fixture(layout)
        self.assertTrue(report["valid"])
        self.assertEqual([str(tiles)], report["dataFiles"])

    def test_snbt_keys_preserve_embedded_line_endings(self):
        text = self.file.with_suffix(".snbt")
        text.write_bytes(b'{entities:[{id:"Chicken",tag:{a\rb:1,a\nb:2,a\r\nb:3}}]}')
        self.assertTrue(inspect_fixture(self.file)["valid"])
        for newline in (b"\r", b"\n", b"\r\n"):
            text.write_bytes(b"{" + newline + b"tiles:[}")
            self.assertEqual("line 2, column 8", inspect_fixture(self.file)["errors"][0]["location"])

    @unittest.skipIf(os.name == "nt", "symlinks can require elevation on Windows")
    def test_dangling_symlink_is_absent(self):
        self.file.with_suffix(".snbt").symlink_to(self.directory / "missing")
        binary = self.file.with_suffix(".nbt")
        binary.write_bytes(gzip.compress(ENTITIES))
        self.assertEqual([str(binary)], inspect_fixture(self.file)["dataFiles"])

    @unittest.skipIf(os.name == "nt", "symlinks can require elevation on Windows")
    def test_inaccessible_sidecar_blocks_fallback(self):
        text = self.file.with_suffix(".snbt")
        text.symlink_to(text.name)
        self.file.with_suffix(".nbt").write_bytes(gzip.compress(ENTITIES))
        report = inspect_fixture(self.file)
        self.assertFalse(report["valid"])
        self.assertEqual(str(text), report["errors"][0]["file"])
        self.assertEqual([], report["dataFiles"])
        self.assertIn("selecting data files", report["skipped"][0])

    def test_invalid_layout_still_reports_sidecars_and_skipped_checks(self):
        text = self.file.with_suffix(".snbt")
        text.write_text("{entities:[]}")
        self.file.write_text("{")
        report = json.loads(self.cli("validate", self.file, "--json", expected=2))
        self.assertEqual([str(text)], report["dataFiles"])
        self.assertIn("layout", " ".join(report["skipped"]).lower())
        self.assertIn(str(text), self.cli("inspect", self.file, expected=2))
        self.file.write_text(json.dumps({
            "size": [0, 1, 1], "layers": [["?"]], "palette": {},
            "annotations": {"labels": {"controller": [5, 0, 0]}},
        }))
        report = inspect_fixture(self.file)
        self.assertNotIn("controller", report["labels"])
        self.assertIn("label bounds", " ".join(report["skipped"]).lower())
        self.assertIn("layer", " ".join(report["skipped"]).lower())
        self.assertIn("unknown palette key", self.cli("validate", self.file, expected=2))

    def test_json_bom_exact_version_and_console_encoding(self):
        layout = '{"size":[1,1,1],"layers":[["S"]],"palette":{"S":{"name":"stone","label":"電"}}}'
        self.file.write_text(layout, encoding="utf-8-sig")
        self.assertIn("stone", self.cli("inspect", self.file, encoding="cp1252"))
        self.assertEqual("電", json.loads(self.cli("inspect", self.file, "--json"))["palette"]["S"]["label"])
        for value, valid in (("2.0", True), ("2.0000000000000001", False)):
            self.file.write_text('{"format_version":' + value + ',' + layout[1:], encoding="utf-8")
            self.assertEqual(valid, inspect_fixture(self.file)["valid"])

    def test_snbt_matches_loader_with_valid_binary_fallback(self):
        self.file.with_suffix(".nbt").write_bytes(gzip.compress(ENTITIES))
        text = self.file.with_suffix(".snbt")
        for content in (
            (RESOURCES / "quoted_coordinates.snbt").read_text(),
            '{"tiles":[{x:0,y:0,z:0}]}',
            (RESOURCES / "unbalanced_snbt_key.snbt").read_text(),
            (RESOURCES / "nbsp_entities.snbt").read_text(encoding="utf-8"),
            (RESOURCES / "trailing_comma.snbt").read_text(),
            (RESOURCES / "colon_in_list.snbt").read_text(),
            '{entities:[{Lore:["first", "minecraft:stone"]}]}',
            '{entities:[{names:[minecraft:stone]}]}',
            '{entities:[{id:1|,Count:1|,Damage:0}]}',
            '{entities:[{id:"Chicken"\x00}]}',
            '{entities:[{id:"Chicken"\n \x00,Age:1}]}',
            "{ }",
            "{tiles:[], }",
            "{entities:[{Riding:{ }}]}",
            r'{entities:[{a\"b\":1}]}',
            r'{entities:[{Name:"abc\\"}]}',
            "{entities: [ ]}",
            '{entities:[{Item:{Count:128b,Damage:2s,HorizonQAItemId:"example:item"}}]}',
            "{entities:[{Item:{Count:true,Damage:2s,id:12s}}]}",
            "{entities:[{Item:{Count:fal\u017fe,Damage:1,id:2}}]}",
        ):
            with self.subTest(content=content):
                text.write_text(content, encoding="utf-8")
                result = inspect_fixture(self.file)
                self.assertEqual([str(text)], result["dataFiles"])
                self.assertFalse(result["valid"])
                self.assertEqual(str(text), result["errors"][0]["file"])
        text.write_text('{entities:[{Item:{Count:127b,Damage:2s,HorizonQAItemId:"example:item"}}]}')
        self.assertTrue(inspect_fixture(self.file)["valid"])
        text.write_text('{entities:[{Item:{Count:"fal\u017fe",Damage:1,id:2}}]}', encoding="utf-8")
        self.assertTrue(inspect_fixture(self.file)["valid"])
        text.write_text("{tiles:[{x:0,y:0,z:0,}]}")
        self.assertTrue(inspect_fixture(self.file)["valid"])
        text.write_text('{entities:[{display:{Name:"Owner: Alex", Lore:["Owner\x00Alex"]}}]}')
        self.assertTrue(inspect_fixture(self.file)["valid"])

    def test_lossy_or_unsupported_hand_edits_point_to_the_selected_file(self):
        text = self.file.with_suffix(".snbt")
        self.file.with_suffix(".nbt").write_bytes(gzip.compress(ENTITIES))
        for edit, message in (
            ("{tiles:[{x:0,y:0,z:0}],tiles:[]}", "duplicate SNBT key 'tiles'"),
            ("{tiles:[0:{x:0,y:0,z:0}]}", "unindexed SNBT lists"),
        ):
            text.write_text(edit)
            report = inspect_fixture(self.file)
            self.assertEqual([str(text)], report["dataFiles"])
            self.assertIn("line 1", report["errors"][0]["location"])
            self.assertIn(message, report["errors"][0]["message"])

    def test_unplaced_tiles_are_reported_without_invalidating_the_layout(self):
        text = self.file.with_suffix(".snbt")
        text.write_text("{tiles:[{x:0,y:0,z:0},{x:5,y:0,z:0}]}")
        report = inspect_fixture(self.file)
        self.assertTrue(report["valid"])
        self.assertEqual(1, len(report["skipped"]))
        self.assertIn("$.tiles[1]", report["skipped"][0])
        self.assertIn("[5, 0, 0]", report["skipped"][0])
        text.unlink()
        legacy = self.directory / "my fixture.v2_tiles.nbt"
        legacy.write_bytes(gzip.compress(b"\x0a\0\0\x0a\0\x050,0,0\0\x0a\0\x050,1,0\0\0"))
        report = inspect_fixture(self.file)
        self.assertTrue(report["valid"])
        self.assertEqual(1, len(report["skipped"]))
        self.assertIn("$['0,1,0']", report["skipped"][0])
        self.assertIn(str(legacy), report["skipped"][0])

    def test_duplicate_tile_positions_keep_only_the_last_tile(self):
        text = self.file.with_suffix(".snbt")
        unsafe = '{id:"A",x:0,y:0,z:0,Item:{id:12s,Count:1b,Damage:1s}}'
        other = '{id:"B",x:0,y:0,z:0}'
        for value in ("0", "0.5d", "4294967296L"):
            replacement = other.replace("x:0", f"x:{value}")
            text.write_text("{tiles:[" + unsafe + "," + replacement + "]}")
            report = inspect_fixture(self.file)
            self.assertTrue(report["valid"], report)
            self.assertIn("$.tiles[0] is replaced by $.tiles[1]", report["skipped"][0])
        text.write_text("{tiles:[" + other + "," + unsafe + "]}")
        report = inspect_fixture(self.file)
        self.assertEqual("$.tiles[1].Item", report["errors"][0]["location"])
        self.assertIn("$.tiles[0] is replaced by $.tiles[1]", report["skipped"][0])
        text.write_text("{tiles:[" + unsafe + "," + other.replace("x:0", "x:0.999999999f") + "]}")
        self.assertEqual("$.tiles[0].Item", inspect_fixture(self.file)["errors"][0]["location"])

    def test_numeric_spelling_cannot_hide_legacy_stacks(self):
        self.file.with_suffix(".nbt").write_bytes(gzip.compress(ENTITIES))
        text = self.file.with_suffix(".snbt")
        for count in ("1b", "+" + "0" * 4300 + "1b"):
            for x, valid in (("0.9999999701976776f", False), ("0.9999999701976777f", True)):
                text.write_text(
                    "{tiles:[{x:" + x + ",y:0,z:0,Item:{id:12s,Count:" + count +
                    ",Damage:1s}},{x:1,y:0,z:0}]}"
                )
                report = inspect_fixture(self.file)
                self.assertEqual([str(text)], report["dataFiles"])
                self.assertEqual(valid, report["valid"], report)
                if not valid:
                    self.assertIn("unsafe numeric", report["errors"][0]["message"])

    def test_unrecognized_combined_tags_are_identified_as_ignored(self):
        text = self.file.with_suffix(".snbt")
        text.write_text("{tile:[{x:0,y:0,z:0}],entities:[]}")
        report = inspect_fixture(self.file)
        self.assertTrue(report["valid"])
        self.assertIn("'tile'", report["skipped"][0])
        self.assertIn(str(text), report["skipped"][0])

    def test_ignored_annotation_and_entity_keys_are_reported(self):
        layout = json.loads(self.file.read_text())
        layout["annotations"]["label"] = {"unused": [9, 9, 9]}
        self.file.write_text(json.dumps(layout))
        text = self.file.with_suffix(".snbt")
        text.write_text('{entities:[{id:"Chicken"},{"id":"Chicken"}]}')
        report = inspect_fixture(self.file)
        self.assertTrue(report["valid"])
        self.assertEqual({"stone": [0, 0, 0]}, report["labels"])
        self.assertEqual(2, len(report["skipped"]))
        self.assertIn("$.annotations['label']", report["skipped"][0])
        self.assertIn("$.entities[1]", report["skipped"][1])
        self.assertIn("tile entities", " ".join(report["unverified"]))

    def test_ignored_layout_keys_include_their_locations(self):
        layout = json.loads(self.file.read_text())
        layout["annotation"] = layout.pop("annotations")
        layout["palette"]["S"]["mata"] = 5
        self.file.write_text(json.dumps(layout))
        report = inspect_fixture(self.file)
        self.assertTrue(report["valid"])
        self.assertEqual({}, report["labels"])
        self.assertIn("$['annotation']", report["skipped"][0])
        self.assertIn("$.palette['S']['mata']", report["skipped"][1])

    def test_repeated_unknown_symbols_report_count_and_first_location(self):
        self.file.write_text('{"size":[3,1,2],"palette":{},"layers":[[".??","?XX"]]}')
        errors = inspect_fixture(self.file)["errors"]
        self.assertEqual(2, len(errors))
        self.assertEqual("$.layers[0][0][1]", errors[0]["location"])
        self.assertIn("3 occurrences", errors[0]["message"])
        self.assertEqual("$.layers[0][1][1]", errors[1]["location"])
        self.assertIn("2 occurrences", errors[1]["message"])

    def test_display_labels_can_contain_raw_control_characters(self):
        self.file.write_text('{"size":[1,1,1],"layers":[["S"]],"palette":{"S":{"name":"stone","label":"A\x02B"}}}')
        result = json.loads(self.cli("inspect", self.file, "--json"))
        self.assertEqual("A\x02B", result["palette"]["S"]["label"])

    def test_binary_modified_utf8_and_legacy_locations(self):
        binary = self.file.with_suffix(".nbt")
        legacy = self.directory / "my fixture.v2_tiles.nbt"
        legacy.write_bytes(gzip.compress(bytes.fromhex("0a0000 01 0005 302c302c30 01 00")))
        # A supplementary character in the root name requires two Java surrogate code units.
        binary.write_bytes(gzip.compress(bytes.fromhex("0a0006 eda0bd edb880 00")))
        self.assertTrue(inspect_fixture(self.file)["valid"])
        binary.write_bytes(gzip.compress(bytes.fromhex("0a0004 f09f9880 00")))
        error = inspect_fixture(self.file)["errors"][0]
        self.assertEqual(str(binary), error["file"])
        self.assertEqual("byte 3", error["location"])
        binary.write_bytes(gzip.compress(bytes.fromhex("0a0004 c0806180 00")))
        self.assertEqual("byte 6", inspect_fixture(self.file)["errors"][0]["location"])
        binary.unlink()
        self.assertEqual("$['0,0,0']", inspect_fixture(self.file)["errors"][0]["location"])

    def test_binary_gzip_header_checksum(self):
        binary = self.file.with_suffix(".nbt")
        compressed = gzip.compress(ENTITIES)
        header = compressed[:3] + b"\x02" + compressed[4:10]  # FHCRC
        crc = zlib.crc32(header) & 0xFFFF
        for checksum in (crc, crc ^ 1):
            binary.write_bytes(header + checksum.to_bytes(2, "little") + compressed[10:])
            result = inspect_fixture(self.file)
            self.assertEqual(checksum == crc, result["valid"], result)
            if checksum != crc:
                self.assertEqual(str(binary), result["errors"][0]["file"])
                self.assertIn("gzip", result["errors"][0]["message"])

    def test_binary_compound_and_list_depth_limits(self):
        binary = self.file.with_suffix(".nbt")
        for depth in (512, 513):
            root = b"\x0a\0\0"
            compound = root + b"\x0a\0\x01x" * depth + b"\0" * (depth + 1)
            nested_list = root + b"\x09\0\x01x" + b"\x09\0\0\0\x01" * (depth - 1) + b"\0" * 6
            for payload in (compound, nested_list):
                binary.write_bytes(gzip.compress(payload))
                result = inspect_fixture(self.file)
                self.assertEqual(depth == 512, result["valid"], result)
                if depth > 512:
                    self.assertIn("depth", result["errors"][0]["message"])

    def test_bad_rows_symbols_and_labels_have_file_and_location(self):
        layout = json.loads((EXAMPLES / "ebf.json").read_text())
        layout["layers"][2][1] = "A?"
        layout["annotations"]["labels"]["controller"] = [3, 0, 0]
        self.file.write_text(json.dumps(layout))
        before = snapshot(self.directory)
        text = self.cli("validate", self.file, expected=2)
        for field in (str(self.file), "$.layers[2][1]", "width 3", "'?'", "[1, 2, 1]", "controller", "[3, 0, 0]"):
            self.assertIn(field, text)
        result = json.loads(self.cli("inspect", self.file, "--json", expected=2))
        self.assertFalse(result["valid"])
        self.assertEqual(2, result["exitCode"])
        self.assertEqual(3, len(result["errors"]))
        for error in result["errors"]:
            self.assertEqual(str(self.file), error["file"])
            self.assertTrue(error["location"].startswith("$."))
        self.assertEqual(before, snapshot(self.directory))

    def test_malformed_layout_fields(self):
        original = json.loads(self.file.read_text())
        for field, value, location in (
            ("size", [0, 1, 1], "$.size"),
            ("size", [1, True, 1], "$.size"),
            ("size", [1, 2], "$.size"),
            ("size", [1, 1.5, 1], "$.size"),
            ("size", [2**31, 1, 1], "$.size"),
            ("layers", [], "$.layers"),
            ("layers", [["S"], ["S"]], "$.layers"),
            ("layers", [[]], "$.layers[0]"),
            ("layers", [["S", "S"]], "$.layers[0]"),
            ("layers", [["SS"]], "$.layers[0][0]"),
            ("layers", [[1]], "$.layers[0][0]"),
            ("palette", [], "$.palette"),
            ("palette", {".": {"name": "invalid"}}, "$.palette['.']"),
            ("palette", {"S": {"name": ""}}, "$.palette['S'].name"),
            ("palette", {"SS": {"name": "invalid"}}, "$.palette['SS']"),
            ("annotations", {"labels": {"p": [-1, 0, 0]}}, "$.annotations.labels['p']"),
            ("annotations", {"labels": {"p": [0, False, 0]}}, "$.annotations.labels['p']"),
        ):
            with self.subTest(field=field, value=value):
                self.file.write_text(json.dumps({**original, field: value}))
                self.assertEqual(location, inspect_fixture(self.file)["errors"][0]["location"])

    def test_invalid_path_still_produces_a_report(self):
        path = "a\0b.json"
        report = inspect_fixture(path)
        self.assertEqual(2, report["exitCode"])
        self.assertEqual(path, report["errors"][0]["file"])
        self.assertTrue(report["skipped"])

    def test_bad_json_still_produces_a_report(self):
        for data in (
            b'{"size": [1,NaN,1]}',
            b'{"size": 1, "size": 2}',
            b'\xff',
            rb'{"size":[1,1,1],"layers":[["."]],"palette":{"\ud800":{"name":"bad"}}}',
        ):
            with self.subTest(data=data):
                self.file.write_bytes(data)
                self.assertIn("Error", self.cli("inspect", self.file, expected=2))
                report = json.loads(self.cli("validate", self.file, "--json", expected=2))
                self.assertEqual(str(self.file), report["errors"][0]["file"])

    def test_broken_binary_masks_valid_legacy_files(self):
        binary = self.file.with_suffix(".nbt")
        shutil.copyfile(EXAMPLES / "ebf_tiles.nbt", self.directory / "my fixture.v2_tiles.nbt")
        for data in (
            gzip.compress(ENTITIES)[:-1],
            gzip.compress(b"\x01\x00\x00\x00"),
            gzip.compress(b"\x0a\x00\x00\x09\x00\x00\xff\x00\x00\x00\x00\x00"),
            gzip.compress(b"\x0a\x00\x00\x07\x00\x00\xff\xff\xff\xff"),
            gzip.compress(b"\x0a\x00\x00\x0b\x00\x00\x7f\xff\xff\xff"),
        ):
            with self.subTest(data=data):
                binary.write_bytes(data)
                result = inspect_fixture(self.file)
                self.assertEqual([str(binary)], result["dataFiles"])
                self.assertEqual(str(binary), result["errors"][0]["file"])

    def test_invalid_sidecar_shapes(self):
        text = self.file.with_suffix(".snbt")
        for content, location in (
            ("[]", "$"),
            ("{tiles: 1}", "$.tiles"),
            ("{tiles: [{x: 0, y: 1}]}", "$.tiles[0]"),
            ("{entities: {}}", "$.entities"),
            ("{entities: [{Item: {HorizonQAItemId: 1}}]}", "$.entities[0].Item"),
        ):
            with self.subTest(content=content):
                text.write_text(content)
                error = inspect_fixture(self.file)["errors"][0]
                self.assertEqual(str(text), error["file"])
                self.assertEqual(location, error["location"])

    def test_shared_fixtures_match_the_game_loader(self):
        """HybridStructureLoaderTest loads the same files, so the loader and this tool cannot drift."""
        for expected in ("valid", "invalid"):
            files = sorted((RESOURCES / "shared" / expected).glob("*.json"))
            self.assertTrue(files)
            for path in files:
                with self.subTest(expected=expected, name=path.stem):
                    report = inspect_fixture(path)
                    self.assertEqual(expected == "valid", report["valid"], report["errors"])

    def test_existing_loader_cases(self):
        for name in (
            "bad_label_bounds", "bad_label_coords", "bad_label_name", "malformed", "bad_snbt",
            "quoted_coordinates", "unbalanced_snbt_key", "nbsp_entities", "trailing_comma", "colon_in_list", "unreadable",
            "non_integer_version", "unsupported_version", "legacy_numeric_stack", "missing",
        ):
            with self.subTest(name=name):
                report = inspect_fixture(RESOURCES / f"{name}.json")
                self.assertFalse(report["valid"])
                self.assertTrue(report["errors"])
        self.assertEqual(1, inspect_fixture(RESOURCES / "missing_version.json")["formatVersion"])
        for name in ("snbt", "exported_keys", "annotated", "current_numeric_stack", "scheme_unknown", "missing_named_stack"):
            with self.subTest(name=name):
                report = inspect_fixture(RESOURCES / f"{name}.json")
                self.assertTrue(report["valid"], report["errors"])
                self.assertTrue(report["unverified"])
