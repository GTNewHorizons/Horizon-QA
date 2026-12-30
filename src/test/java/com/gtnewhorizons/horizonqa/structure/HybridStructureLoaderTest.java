package com.gtnewhorizons.horizonqa.structure;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizons.horizonqa.api.SchemeBlockNames;

public class HybridStructureLoaderTest {

    @BeforeClass
    public static void registerTestScheme() {
        SchemeBlockNames.register(
            "test:",
            name -> name.equals("test:a") ? new SchemeBlockNames.BlockRef("minecraft:stone", 3) : null,
            (block, meta) -> null);
    }

    @Test
    public void schemeNamesResolveToTheirBlock() throws Exception {
        HybridStructureTemplate.PaletteEntry entry = HybridStructureLoader.load("horizonqatest:scheme_named")
            .getPalette()[1];

        assertEquals("minecraft:stone", entry.name);
        assertEquals(3, entry.meta);
        assertEquals("A", entry.label);
    }

    @Test
    public void schemeNamesTakeNoMetaAndMustResolve() {
        IOException withMeta = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:scheme_meta"));
        assertTrue(
            withMeta.getMessage()
                .contains("which takes no meta"));

        IOException unknown = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:scheme_unknown"));
        assertTrue(
            unknown.getMessage()
                .contains("names unknown block test:missing"));
    }

    /**
     * {@code tools/tests/test_hqa_fixture.py} checks the same files, so the loader and the offline tool cannot drift.
     */
    @Test
    public void sharedFixturesMatchTheOfflineTool() throws Exception {
        List<String> disagreements = new ArrayList<>();
        for (String expected : new String[] { "valid", "invalid" }) {
            String folder = "shared/" + expected;
            File[] files = new File(
                getClass().getResource("/assets/horizonqatest/horizonqastructures/" + folder)
                    .toURI()).listFiles((dir, name) -> name.endsWith(".json"));
            assertTrue(folder, files.length > 0);
            for (File file : files) {
                String name = file.getName()
                    .replace(".json", "");
                String actual = "valid";
                try {
                    HybridStructureLoader.load("horizonqatest:" + folder + "/" + name);
                } catch (TemplateException e) {
                    actual = "invalid";
                }
                if (!actual.equals(expected)) disagreements.add(name + " should be " + expected);
            }
        }
        assertEquals(Collections.emptyList(), disagreements);
    }

    @Test
    public void missingTemplateThrowsTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:missing"));

        assertTrue(
            error.getMessage()
                .contains("Structure template resource not found"));
    }

    @Test
    public void malformedTemplateThrowsTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:malformed"));

        assertTrue(
            error.getMessage()
                .contains("Malformed template 'horizonqatest:malformed'"));
    }

    @Test
    public void unreadableExistingTilesNbtThrowsTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:unreadable"));

        assertTrue(
            error.getMessage()
                .contains("unreadable legacy tile entity data"));
        assertTrue(
            error.getMessage()
                .contains("unreadable_tiles.nbt"));
    }

    @Test
    public void exportedSnbtKeepsBareKeysAndEscapedQuotes() throws Exception {
        NBTTagCompound tag = HybridStructureLoader.load("horizonqatest:exported_keys")
            .getTileEntity(0, 0, 0)
            .getCompoundTag("tag");
        assertEquals("empty key", tag.getString(""));
        assertEquals(7, tag.getInteger("\"a\\\"b\""));
        assertEquals(42, tag.getInteger("\"slot [0]\""));
        assertEquals(10, tag.getInteger("\u00a0HorizonQAItemId"));
        assertEquals(1, tag.getByte("Silk Touch"));
        assertEquals("path\\\" end", tag.getString("Text"));
        assertArrayEquals(new int[] { 1, 2, -3 }, tag.getIntArray("Values"));
    }

    @Test
    public void snbtRejectsUnbalancedKeyQuotesAndNonBreakingSpaceBeforeEntities() {
        TemplateException unbalanced = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:unbalanced_snbt_key"));
        assertTrue(
            unbalanced.getMessage()
                .contains("Unbalanced quotation"));
        TemplateException space = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:nbsp_entities"));
        assertTrue(
            space.getMessage()
                .contains("'entities' must be a list"));
    }

    @Test
    public void whitespaceAfterTrailingCompoundCommaFailsToLoad() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:trailing_comma"));
        assertTrue(
            error.getMessage()
                .contains("Unable to locate name/value separator"));
    }

    @Test
    public void colonInQuotedSnbtListElementFailsToLoad() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:colon_in_list"));
        assertTrue(
            error.getMessage()
                .contains("Unbalanced quotation"));
    }

    @Test
    public void quotedSnbtKeysDoNotSupplyTileCoordinates() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:quoted_coordinates"));
        assertTrue(
            error.getMessage()
                .contains("must contain x, y, and z"));
    }

    @Test
    public void snbtDataLoadsTilesAndEntities() throws Exception {
        HybridStructureTemplate template = HybridStructureLoader.load("horizonqatest:snbt");

        NBTTagCompound tile = template.getTileEntity(0, 0, 0);
        assertEquals("TestTile", tile.getString("id"));

        NBTTagList entities = template.getEntities();
        assertEquals(1, entities.tagCount());
        assertEquals(
            "Item",
            entities.getCompoundTagAt(0)
                .getString("id"));
    }

    @Test
    public void missingFormatVersionDefaultsToItemFreeLegacyFormat() throws Exception {
        HybridStructureTemplate template = HybridStructureLoader.load("horizonqatest:missing_version");

        assertEquals(
            0,
            template.getEntities()
                .tagCount());
    }

    @Test
    public void legacyNumericItemStackIsRejectedByDefault() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:legacy_numeric_stack"));

        assertTrue(
            error.getMessage()
                .contains("format_version 1"));
        assertTrue(
            error.getMessage()
                .contains("unsafe numeric ItemStack ID"));
        assertTrue(
            error.getMessage()
                .contains("$.entities[0].Item"));
        assertTrue(
            error.getMessage()
                .contains("-Dhorizonqa.allowLegacyNumericItemIds=true"));
    }

    @Test
    public void trustedLegacyNumericItemStackStaysRuntimeNativeForMigration() throws Exception {
        HybridStructureTemplate template = HybridStructureLoader.load("horizonqatest:legacy_numeric_stack", true);

        NBTTagCompound item = template.getEntities()
            .getCompoundTagAt(0)
            .getCompoundTag("Item");
        assertTrue(item.hasKey("id", 99));
        assertFalse(item.hasKey("id", 8));
        assertEquals(383, item.getShort("id"));
        assertEquals(1, item.getByte("Count"));
        assertEquals(93, item.getShort("Damage"));
    }

    @Test
    public void currentFormatPreservesUnmarkedNumericItemLikeData() throws Exception {
        HybridStructureTemplate template = HybridStructureLoader.load("horizonqatest:current_numeric_stack");

        NBTTagCompound modData = template.getEntities()
            .getCompoundTagAt(0)
            .getCompoundTag("ModData");
        assertEquals(383, modData.getShort("id"));
        assertEquals(1, modData.getByte("Count"));
        assertEquals(93, modData.getShort("Damage"));
    }

    @Test
    public void missingNamedItemIsRejectedDuringTemplateLoading() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:missing_named_stack"));

        assertTrue(
            error.getMessage()
                .contains("missingmod:missing_item"));
        assertTrue(
            error.getMessage()
                .contains("$.entities[0].Item"));
    }

    @Test
    public void unsupportedFormatVersionIsRejected() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:unsupported_version"));

        assertTrue(
            error.getMessage()
                .contains("unsupported format_version 3"));
        assertTrue(
            error.getMessage()
                .contains("supported versions: 1 and 2"));
    }

    @Test
    public void nonIntegerFormatVersionIsRejected() {
        TemplateException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:non_integer_version"));

        assertTrue(
            error.getMessage()
                .contains("'format_version' must be an integer"));
    }

    @Test
    public void annotationsLoadCoordinateLabels() throws Exception {
        HybridStructureTemplate template = HybridStructureLoader.load("horizonqatest:annotated");

        assertEquals(
            new com.gtnewhorizons.horizonqa.api.TestPos(0, 0, 0),
            template.getAnnotations()
                .get("origin"));
        assertEquals(
            new com.gtnewhorizons.horizonqa.api.TestPos(1, 0, 2),
            template.getAnnotations()
                .get("corner"));
    }

    @Test
    public void invalidAnnotationNameThrowsTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:bad_label_name"));

        assertTrue(
            error.getMessage()
                .contains("label 'bad-name'"));
    }

    @Test
    public void invalidAnnotationCoordinatesThrowTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:bad_label_coords"));

        assertTrue(
            error.getMessage()
                .contains("must contain exactly three coordinates"));
    }

    @Test
    public void outOfBoundsAnnotationThrowsTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:bad_label_bounds"));

        assertTrue(
            error.getMessage()
                .contains("points outside template bounds"));
    }

    @Test
    public void malformedSnbtThrowsTemplateException() {
        IOException error = assertThrows(
            TemplateException.class,
            () -> HybridStructureLoader.load("horizonqatest:bad_snbt"));

        assertTrue(
            error.getMessage()
                .contains("unreadable structure data"));
        assertTrue(
            error.getMessage()
                .contains("bad_snbt.snbt"));
    }

    @Test
    public void generatedSnbtRoundTripsCombinedStructureData() throws Exception {
        NBTTagCompound tileData = new NBTTagCompound();
        NBTTagCompound tile = new NBTTagCompound();
        tile.setString("id", "TestTile");
        tile.setInteger("x", 0);
        tile.setInteger("y", 0);
        tile.setInteger("z", 0);
        tileData.setTag("0,0,0", tile);

        NBTTagCompound entityData = new NBTTagCompound();
        NBTTagList entities = new NBTTagList();
        NBTTagCompound entity = new NBTTagCompound();
        entity.setString("id", "Item");
        entity.setString("CustomName", "");
        entities.appendTag(entity);
        entityData.setTag("entities", entities);

        String snbt = StructureNbt.toSnbt(StructureNbt.combine(tileData, entityData));
        assertTrue(snbt.contains("tiles:"));
        assertTrue(snbt.contains("id: \"TestTile\""));
        assertTrue(snbt.contains("CustomName: \"\""));

        StructureNbt.StructureData structureData = StructureNbt.splitCombined(
            StructureNbt.parseSnbt(snbt, "horizonqatest:generated", "generated.snbt"),
            "horizonqatest:generated",
            "generated.snbt");

        assertEquals(
            "TestTile",
            structureData.tileData()
                .getCompoundTag("0,0,0")
                .getString("id"));
        assertEquals(
            1,
            structureData.entityData()
                .getTagList("entities", 10)
                .tagCount());
        NBTTagCompound loadedEntity = structureData.entityData()
            .getTagList("entities", 10)
            .getCompoundTagAt(0);
        assertEquals("", loadedEntity.getString("CustomName"));
        assertFalse("\"\"".equals(loadedEntity.getString("CustomName")));
    }

    @Test
    public void generatedSnbtEscapesQuotedStringValues() throws Exception {
        NBTTagCompound structureData = new NBTTagCompound();
        NBTTagList entities = new NBTTagList();
        NBTTagCompound entity = new NBTTagCompound();
        entity.setString("id", "Item");
        entity.setString("CustomName", "Bob \"The Test\"");
        entities.appendTag(entity);
        structureData.setTag("entities", entities);

        String snbt = StructureNbt.toSnbt(structureData);
        assertTrue(snbt.contains("CustomName: \"Bob \\\"The Test\\\"\""));
        assertTrue(StructureNbt.isLosslessSnbt(structureData, snbt));
        assertNotNull(StructureNbt.toSnbtIfLossless(structureData));

        NBTTagCompound parsed = StructureNbt.parseSnbt(snbt, "horizonqatest:generated", "generated.snbt");
        assertEquals(
            "Bob \"The Test\"",
            parsed.getTagList("entities", 10)
                .getCompoundTagAt(0)
                .getString("CustomName"));
    }

    @Test
    public void unsafeSnbtKeysRequireBinaryStructureData() {
        NBTTagCompound structureData = new NBTTagCompound();
        NBTTagList tiles = new NBTTagList();
        NBTTagCompound tile = new NBTTagCompound();
        NBTTagCompound forgeData = new NBTTagCompound();
        forgeData.setString("modid:foo", "bar");
        tile.setString("id", "TestTile");
        tile.setInteger("x", 0);
        tile.setInteger("y", 0);
        tile.setInteger("z", 0);
        tile.setTag("ForgeData", forgeData);
        tiles.appendTag(tile);
        structureData.setTag("tiles", tiles);

        String snbt = StructureNbt.toSnbt(structureData);
        assertFalse(StructureNbt.isLosslessSnbt(structureData, snbt));
        assertNull(StructureNbt.toSnbtIfLossless(structureData));
    }
}
