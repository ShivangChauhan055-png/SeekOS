package dev.seekos.desktop;

import dev.seekos.storage.SqliteIndexStore;
import dev.seekos.storage.WorkspaceIndex;
import dev.seekos.storage.WorkspaceIndex.Hit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static dev.seekos.desktop.SearchView.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkspaceTest {
    @TempDir Path home;
    Path db, left, right;
    WorkspaceIndex index;

    @BeforeEach void open() throws IOException {
        home = home.toRealPath();
        db = home.resolve("local index.sqlite");
        left = Files.createDirectories(home.resolve("A/Code"));
        right = Files.createDirectories(home.resolve("B/Code"));
        index = new WorkspaceIndex(db);
        index.initialize();
    }

    private void populate() throws IOException {
        for (Path root : List.of(left, right)) {
            Files.writeString(root.resolve("Common.java"), "class Common { int needle; }");
            Files.writeString(root.resolve("my notes 例.md"), "# Needle");
            Files.writeString(root.resolve("A.txt"), "a needle");
            new SqliteIndexStore(db).refresh(root);
        }
    }

    @Test void opensExistingCliDatabaseAndResolvesDuplicateNamesAfterRestart() throws Exception {
        populate();
        var reopened = new WorkspaceIndex(db);
        assertEquals(List.of(left, right), reopened.initialize());
        var files = reopened.search("class:Common").stream().map(Hit::path).toList();
        assertEquals(List.of(left.resolve("Common.java"), right.resolve("Common.java")), files);
        assertEquals(6, reopened.search("").size());
    }

    @Test void rollbackOnDuplicateOrNestedRoot() throws Exception {
        index.register(List.of(left));
        assertThrows(IOException.class, () -> index.register(List.of(right, left)));
        assertThrows(IOException.class, () -> index.register(List.of(left.resolve("src"))));
        assertThrows(IOException.class, () -> index.register(List.of(left.getParent())));
        assertEquals(List.of(left), index.initialize());
    }

    @Test void removalRetainsFilesAndOtherRootsSharedTerms() throws Exception {
        populate();
        index.remove(left);
        assertTrue(Files.isRegularFile(left.resolve("Common.java")));
        assertEquals(3, index.search("needle").size());
        assertEquals(right, index.search("class:Common").getFirst().root());
        index.remove(right);
        assertTrue(index.search("").isEmpty());
        assertTrue(new SqliteIndexStore(db).search("needle").isEmpty());
    }

    @Test void filterCountsAreScopedBeforeApplyingTabAndSort() throws Exception {
        populate();
        var view = filter(index.search("NEEDLE"), Scope.SEARCH, right, 3, Sort.NAME, Set.of(), List.of());
        assertArrayEquals(new int[]{3, 1, 0, 2}, view.counts());
        assertEquals(List.of("A.txt", "my notes 例.md"), view.hits().stream().map(Hit::name).toList());
        assertTrue(view.hits().stream().allMatch(h -> h.root().equals(right)));
    }

    @Test void selectionUsesFullIdentityAcrossSortAndFallsBackOnDeletion() throws Exception {
        populate();
        var data = index.search("needle");
        var hit = data.getLast();
        var recent = List.of(hit.path(), data.getFirst().path());
        var model = filter(data, Scope.RECENT, null, 0, Sort.DEFAULT, Set.of(), recent);
        assertEquals(0, model.selected(hit));
        assertEquals(1, model.selected(data.getFirst()));
        var single = filter(data, Scope.STARRED, null, 0, Sort.TYPE, Set.of(hit.path()), recent);
        assertEquals(List.of(hit), single.hits());
        assertEquals(0, single.selected(data.getFirst()));
        assertEquals(-1, filter(data, Scope.STARRED, null, 0, Sort.DEFAULT, Set.of(), recent).selected(hit));
    }

    @Test void savedIdentitiesArePrunedOnlyAfterACommittedRemoval() throws Exception {
        populate();
        var file = right.resolve("A.txt");
        Files.delete(file);
        var both = Set.of(file, left.resolve("A.txt"));
        assertTrue(index.missing(both).isEmpty());
        new SqliteIndexStore(db).refresh(right);
        assertEquals(Set.of(file), index.missing(both));
    }

    @Test void fileAccessChecksAuthorizationTraversalAndMissingFiles() throws Exception {
        populate();
        var access = new FileAccess();
        var h = index.search("class:Common").getFirst();
        assertThrows(IOException.class, () -> access.resolve(h));
        access.authorize(List.of(left));
        assertEquals(left.resolve("Common.java"), access.resolve(h));
        assertThrows(IllegalArgumentException.class, () -> new Hit(left, right, h.result()));
        assertThrows(IllegalArgumentException.class, () -> new Hit(left, Path.of("../unsafe"), h.result()));
        Files.delete(h.path());
        assertThrows(IOException.class, () -> access.resolve(h));
    }

    @Test void validateBeforeSchedulingSql() {
        for (String bad : List.of("?", "calls:", "uses:X type:pdf", "x".repeat(2049), "fake:x")) {
            assertThrows(IllegalArgumentException.class, () -> validate(bad));
        }
        assertTrue(validate("").words().isEmpty());
        assertEquals(2, validate("uses:HashMap calls:getOrDefault").filters().size());
    }
}
