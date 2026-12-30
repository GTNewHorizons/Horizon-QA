package com.gtnewhorizons.horizonqa.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import com.gtnewhorizons.horizonqa.HorizonQAProperties.SelectorType;
import com.gtnewhorizons.horizonqa.HorizonQAProperties.TestSelector;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;

public class GameTestSelectionTest {

    @Test
    public void selectorsDeduplicateAndPreserveDiscoveryOrder() throws NoSuchMethodException {
        List<GameTestDefinition> validTests = Arrays
            .asList(definition("moda:Suite.first"), definition("moda:Suite.extra"), definition("modb:Suite.second"));
        List<TestSelector> selectors = Arrays.asList(
            new TestSelector(SelectorType.TEST_ID_PREFIX, "modb:Suite.second"),
            new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, "moda"),
            new TestSelector(SelectorType.TEST_ID_PREFIX, "moda:Suite.first"));

        GameTestSelection selection = catalog(validTests, Collections.emptyList(), Collections.emptyList())
            .select(false, selectors);

        assertEquals(validTests, selection.selectedTests());
        assertTrue(
            selection.infrastructureIssues()
                .isEmpty());
    }

    @Test
    public void holderSelectorsAcceptSimpleAndFullyQualifiedClassNames() throws NoSuchMethodException {
        GameTestDefinition dummy = definition("moda:DummyTests.first", DummyTests.class);
        GameTestDefinition other = definition("moda:OtherTests.second", OtherTests.class);
        List<GameTestDefinition> validTests = Arrays.asList(dummy, other);

        GameTestCatalog catalog = catalog(validTests, Collections.emptyList(), Collections.emptyList());
        GameTestSelection simpleName = catalog
            .select(false, Collections.singletonList(new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, "DummyTests")));
        GameTestSelection canonicalName = catalog.select(
            false,
            Collections.singletonList(
                new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, OtherTests.class.getCanonicalName())));
        GameTestSelection binaryName = catalog.select(
            false,
            Collections.singletonList(new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, OtherTests.class.getName())));

        assertEquals(Collections.singletonList(dummy), simpleName.selectedTests());
        assertEquals(Collections.singletonList(other), canonicalName.selectedTests());
        assertEquals(Collections.singletonList(other), binaryName.selectedTests());
    }

    @Test
    public void holderSelectorsMatchDiscoverySkippedDefinitionsWithoutLoadingHolder() {
        GameTestDefinition skipped = GameTestDefinition.skippedAtDiscovery(
            "moda:OptionalTests.test",
            "moda.compat.OptionalTests",
            "",
            20,
            "",
            true,
            0,
            "Required mod is not loaded: optionalmod");

        assertEquals(
            Collections.singletonList(skipped),
            catalog(Collections.singletonList(skipped), Collections.emptyList(), Collections.emptyList())
                .matchingTests("OptionalTests"));
        assertEquals(
            Collections.singletonList(skipped),
            catalog(Collections.singletonList(skipped), Collections.emptyList(), Collections.emptyList())
                .matchingTests("moda.compat.OptionalTests"));
    }

    @Test
    public void unmatchedSelectorsDescribeWhyNothingValidMatched() throws NoSuchMethodException {
        Method method = DummyTests.class.getMethod("test", GameTestHelper.class);
        List<GameTestDefinition> validTests = Collections.singletonList(definition("moda:Suite.first"));
        List<InvalidTestDefinition> invalidTests = Collections
            .singletonList(new InvalidTestDefinition("bad:Broken.test", method, Collections.emptyList()));
        List<DuplicateTestId> duplicateIds = Collections
            .singletonList(new DuplicateTestId("dupe:Suite.same", Collections.singletonList(method)));
        List<TestSelector> selectors = Arrays.asList(
            new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, "missing"),
            new TestSelector(SelectorType.TEST_ID_PREFIX, "bad:Broken.test"),
            new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, "dupe"));

        GameTestSelection selection = catalog(validTests, invalidTests, duplicateIds).select(false, selectors);

        assertEquals(Collections.emptyList(), selection.selectedTests());
        assertEquals(
            3,
            selection.infrastructureIssues()
                .size());
        assertEquals(
            "UNMATCHED_SELECTOR",
            selection.infrastructureIssues()
                .get(0)
                .kind());
        assertEquals(
            "INVALID_TEST_SELECTION",
            selection.infrastructureIssues()
                .get(1)
                .kind());
        assertEquals(
            "DUPLICATE_TEST_SELECTION",
            selection.infrastructureIssues()
                .get(2)
                .kind());
    }

    @Test
    public void holderSelectorsDiagnoseInvalidAndDuplicateDefinitions() throws NoSuchMethodException {
        Method invalidMethod = InvalidHolderTests.class.getMethod("test", GameTestHelper.class);
        Method duplicateMethod = DuplicateHolderTests.class.getMethod("test", GameTestHelper.class);
        List<InvalidTestDefinition> invalidTests = Collections.singletonList(
            new InvalidTestDefinition("moda:InvalidHolderTests.test", invalidMethod, Collections.emptyList()));
        List<DuplicateTestId> duplicateIds = Collections.singletonList(
            new DuplicateTestId("moda:DuplicateHolderTests.test", Collections.singletonList(duplicateMethod)));
        List<TestSelector> selectors = Arrays.asList(
            new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, "InvalidHolderTests"),
            new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, DuplicateHolderTests.class.getName()));

        GameTestSelection selection = catalog(Collections.emptyList(), invalidTests, duplicateIds)
            .select(false, selectors);

        assertEquals(
            "INVALID_TEST_SELECTION",
            selection.infrastructureIssues()
                .get(0)
                .kind());
        assertEquals(
            "DUPLICATE_TEST_SELECTION",
            selection.infrastructureIssues()
                .get(1)
                .kind());
    }

    @Test
    public void noSelectedTestsDiagnosticIsSpecific() {
        GameTestSelection.SelectionIssue issue = GameTestSelection.noSelectedTests(true, "");

        assertEquals("selection:noTestsSelected", issue.id());
        assertEquals("NO_TESTS_SELECTED", issue.kind());
        assertEquals("<all valid tests>", issue.selector());
    }

    private static GameTestCatalog catalog(List<GameTestDefinition> tests, List<InvalidTestDefinition> invalidTests,
        List<DuplicateTestId> duplicateIds) {
        return new GameTestCatalog(
            tests,
            Collections.emptyMap(),
            Collections.emptyMap(),
            invalidTests,
            Collections.emptyList(),
            duplicateIds,
            Collections.emptyList());
    }

    private static GameTestDefinition definition(String testId) throws NoSuchMethodException {
        return definition(testId, DummyTests.class);
    }

    private static GameTestDefinition definition(String testId, Class<?> holderClass) throws NoSuchMethodException {
        return new GameTestDefinition(testId, holderClass.getMethod("test", GameTestHelper.class), "", 20, "", true, 0);
    }

    public static final class DummyTests {

        public static void test(GameTestHelper helper) {}
    }

    public static final class OtherTests {

        public static void test(GameTestHelper helper) {}
    }

    public static final class InvalidHolderTests {

        public static void test(GameTestHelper helper) {}
    }

    public static final class DuplicateHolderTests {

        public static void test(GameTestHelper helper) {}
    }
}
