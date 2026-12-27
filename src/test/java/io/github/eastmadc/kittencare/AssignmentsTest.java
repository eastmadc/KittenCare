package io.github.eastmadc.kittencare;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AssignmentsTest {
    private static final UUID A = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000000");
    private static final UUID B = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000000");
    private static final String CONFIG = """
            # Owner comment
            schema-version: 1
            permission-profile: keep
            profiles:
              keep: {players: [], keep-inventory: true}
              safe: {players: [], protect: true, protect-tamed: true, worlds: [Home]}
              'on': {players: [], ignore-mobs: [wolf]}
            """;

    @TempDir Path folder;
    private Path config;
    private Path file;

    @BeforeEach
    void setUp() throws IOException {
        config = Files.writeString(folder.resolve("config.yml"), CONFIG);
        file = folder.resolve("assignments.yml");
    }

    private Assignments load() throws IOException {
        return Assignments.load(folder, "wolf"::equals);
    }

    @Test
    void editsSurviveRestartWithoutRewritingConfigOrChangingOldSnapshots() throws IOException {
        var start = load();
        assertFalse(Files.exists(file));
        var saved = start.player(A, "safe").mob(B, "wolf");
        assertEquals(start.effective().profiles(), saved.effective().profiles());
        assertSame(start.effective().permission(), saved.effective().permission());
        assertTrue(start.effective().players().isEmpty());
        assertTrue(start.effective().pets().isEmpty());
        assertEquals(0, saved.conflicts());
        assertEquals(saved.effective(), load().effective());
        assertTrue(saved.effective().resolve(A, false, "Home", "survival").protect());
        assertTrue(saved.effective().protectsTamed(A, "Home"));
        assertNull(saved.effective().resolve(A, true, "Elsewhere", "survival"));
        assertTrue(saved.effective().pets().get(B).matches("wolf", "Elsewhere"));
        assertThrows(UnsupportedOperationException.class, saved.effective().pets()::clear);
        assertSame(saved, saved.player(A, "safe").mob(B, "wolf"));

        var moved = saved.player(A, "on");
        assertEquals("on", load().effective().players().get(A).name());
        assertFalse(moved.effective().protectsTamed(A, "Home"));
        var removed = moved.player(A, null);
        assertNull(removed.effective().assigned(A, false));
        assertTrue(removed.effective().assigned(A, true).keepInventory());
        assertTrue(load().effective().pets().containsKey(B));
        assertEquals(start.effective(), removed.mob(B, null).effective());
        assertEquals(start.effective(), load().effective());
        assertEquals(CONFIG, Files.readString(config));
    }

    @Test
    void manualEntriesWinWithinAndAcrossCategoriesEvenAfterAProfileWasRemoved() throws IOException {
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID extra = UUID.randomUUID();
        var original = load().player(A, "safe").mob(B, "wolf").player(c, "safe").mob(d, "cat");
        String manual = """
                schema-version: 1
                profiles:
                  keep: {players: [%s, %s], keep-inventory: true}
                protected-mobs:
                  - {uuid: %s, type: bee, worlds: [Home]}
                  - {uuid: %s, type: villager}
                """.formatted(A, B, c, d);
        Files.writeString(config, manual);
        var loaded = load();
        assertEquals(4, loaded.conflicts());
        assertEquals(Policies.read(new StringReader(manual), "wolf"::equals), loaded.effective());
        assertThrows(IllegalArgumentException.class, () -> loaded.player(A, null));
        assertThrows(IllegalArgumentException.class, () -> loaded.mob(B, null));
        assertThrows(IllegalArgumentException.class, () -> loaded.player(c, "keep"));
        assertThrows(IllegalArgumentException.class, () -> loaded.mob(d, "wolf"));
        assertEquals(4, loaded.player(extra, "keep").conflicts());
        assertEquals(manual, Files.readString(config));
        Files.writeString(config, CONFIG);
        assertEquals(original.effective(), load().player(extra, null).effective());
    }

    @Test
    void invalidCommandsCannotReplaceAnExistingRecord() throws IOException {
        var saved = load().player(A, "safe").mob(B, "wolf");
        String records = Files.readString(file);
        assertThrows(IllegalArgumentException.class, () -> saved.player(A, "missing"));
        assertThrows(IllegalArgumentException.class, () -> saved.player(B, "safe"));
        assertThrows(IllegalArgumentException.class, () -> saved.mob(A, "wolf"));
        assertThrows(IllegalArgumentException.class, () -> saved.mob(B, "zombie"));
        assertThrows(IllegalArgumentException.class, () -> saved.mob(UUID.randomUUID(), "zombie"));
        assertEquals(records, Files.readString(file));
        assertEquals(saved.effective(), load().effective());
    }

    @Test
    void protectReplacesAStaleTypeWithoutChangingTheOldSnapshot() throws IOException {
        var saved = load().mob(B, "wolf");
        var updated = saved.mob(B, "cat");
        assertEquals("wolf", saved.effective().pets().get(B).type());
        assertEquals("cat", updated.effective().pets().get(B).type());
        assertEquals(updated.effective(), load().effective());
    }

    @Test
    void missingProfileNamesTheSettingAndRecoversWithoutRewritingTheAssignment() throws IOException {
        var saved = load().player(A, "safe");
        String records = Files.readString(file);
        Files.writeString(config, CONFIG.replace("safe:", "newname:"));
        var error = assertThrows(IllegalArgumentException.class, this::load);
        assertEquals("Someone still uses the profile safe, which is gone from config.yml. "
                + "Put it back, then run /kittencare reload.", error.getMessage());
        assertEquals(records, Files.readString(file));
        Files.writeString(config, CONFIG);
        assertEquals(saved.effective(), load().effective());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "null", "schema-version: 1\nplayers: {}", "schema-version: 2\nplayers: {}\nprotected-mobs: []",
            "schema-version: 1\nplayers: {}\nprotected-mobs: []\nextra: {}",
            "players: {ID: safe, ID: keep}\nprotected-mobs: []",
            "players: {ID: safe, AAAAAAAA-0000-0000-0000-000000000000: keep}\nprotected-mobs: []",
            "players: {ID: 'secretprofile!'}\nprotected-mobs: []",
            "players: {ID: true}\nprotected-mobs: []", "players: {1-2-3-4-5: safe}\nprotected-mobs: []",
            "players: {ID: safe}\nprotected-mobs: [{uuid: ID, type: wolf}]",
            "players: {}\nprotected-mobs: [{uuid: ID, type: zombie}]",
            "players: {}\nprotected-mobs: [{uuid: ID, type: wolf, worlds: [Home]}]",
            "players: {}\nprotected-mobs: [{uuid: ID, type: wolf}, {uuid: ID, type: cat}]"
    })
    void malformedOrInconsistentFileIsRejectedWithoutRewritingOrExposingValues(String yaml) throws IOException {
        String input = (yaml.startsWith("players:") ? "schema-version: 1\n" : "") + yaml.replace("ID", A.toString());
        Files.writeString(file, input);
        var error = assertThrows(IllegalArgumentException.class, this::load);
        assertTrue(error.getMessage().startsWith("assignments.yml"));
        assertFalse(error.getMessage().contains(A.toString()));
        assertFalse(error.getMessage().contains("secretprofile"));
        assertEquals(input, Files.readString(file));
    }

    @Test
    void syntaxErrorReportsOnlyTheGeneratedFileAndLocation() throws IOException {
        Files.writeString(file, "schema-version: 1\nplayers: {" + A + ": safe, " + A + ": safe}\n");
        var error = assertThrows(IllegalArgumentException.class, this::load);
        assertTrue(error.getMessage().startsWith("assignments.yml, line 2, column "));
        assertFalse(error.getMessage().contains(A.toString()));
        assertNull(error.getCause());
    }

    @Test
    void configDriftRejectsWriteUntilReloadAndRebindsProfileByName() throws IOException {
        var saved = load().player(A, "safe");
        saved.checkUnchanged();
        String records = Files.readString(file);
        Files.writeString(config, CONFIG.replace("Home", "Away"));
        assertThrows(Assignments.StaleFile.class, saved::checkUnchanged);
        var error = assertThrows(Assignments.StaleFile.class, () -> saved.mob(B, "wolf"));
        assertEquals("config.yml was changed. Run /kittencare reload first. Nothing changed.", error.getMessage());
        assertEquals(records, Files.readString(file));
        assertTrue(saved.effective().protectsTamed(A, "Home"));
        assertTrue(saved.effective().pets().isEmpty());
        assertTrue(load().mob(B, "wolf").effective().protectsTamed(A, "Away"));
    }

    @Test
    void aCommentOnlyEditStillBelongsToTheOperator() throws IOException {
        var saved = load().player(A, "safe");
        String text = Files.readString(file);
        String edited = text + "# manual note\n";
        Files.writeString(file, edited);
        assertThrows(Assignments.StaleFile.class, () -> saved.mob(B, "wolf"));
        assertEquals(edited, Files.readString(file));

        Files.writeString(file, text);
        saved.checkUnchanged();
        Files.writeString(config, CONFIG + "# manual note\n");
        assertThrows(Assignments.StaleFile.class, () -> saved.mob(B, "wolf"));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void staleWriterNeverOverwritesNewChangedOrMissingAssignments() throws IOException {
        var start = load();
        var saved = start.player(A, "safe");
        assertThrows(Assignments.StaleFile.class, start::checkUnchanged);
        var error = assertThrows(Assignments.StaleFile.class, () -> start.mob(B, "wolf"));
        assertTrue(error.getMessage().startsWith("assignments.yml was changed."));
        String edited = Files.readString(file).replace("'safe'", "'keep'");
        Files.writeString(file, edited);
        assertThrows(IOException.class, () -> saved.mob(B, "wolf"));
        assertEquals(edited, Files.readString(file));
        var reloaded = load();
        assertTrue(reloaded.effective().players().get(A).keepInventory());
        Files.move(file, folder.resolve("moved.yml"));
        assertThrows(Assignments.StaleFile.class, reloaded::checkUnchanged);
        assertThrows(IOException.class, () -> reloaded.player(A, null));
        assertFalse(Files.exists(file));
        try (var paths = Files.list(folder)) {
            assertEquals(2, paths.count());
        }
    }

    @Test
    void fixedTemporaryFileRecoversAfterInterruptionWithNormalPermissions() throws IOException {
        Path temp = Files.writeString(folder.resolve("assignments.yml.tmp"), "unfinished");
        var saved = load().player(A, "safe");
        assertFalse(Files.exists(temp));
        assertEquals(saved.effective(), load().effective());
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class) != null) {
            assertEquals(Files.getPosixFilePermissions(config), Files.getPosixFilePermissions(file));
        }
    }

    @Test
    void occupiedTemporaryPathPreservesTheOriginalAndAllowsRetry() throws IOException {
        var saved = load().player(A, "safe");
        var temp = Files.createDirectory(folder.resolve("assignments.yml.tmp"));
        assertThrows(IOException.class, () -> saved.mob(B, "wolf"));
        assertTrue(Files.isDirectory(temp));
        assertEquals(saved.effective(), load().effective());
        Files.move(temp, folder.resolve("moved"));
        assertEquals(saved.mob(B, "wolf").effective(), load().effective());
    }

    @Test
    void readErrorsKeepTheSystemCauseSeparateFromTheMessage() throws IOException {
        Files.write(config, new byte[] {(byte) 0xff});
        var failure = assertThrows(IOException.class, this::load);
        assertEquals("config.yml could not be read.", failure.getMessage());
        assertInstanceOf(MalformedInputException.class, failure.getCause());
    }

    @Test
    void unreadableAssignmentsFailClosedAndCanBeRetried() throws IOException {
        var start = load();
        Files.createDirectory(file);
        assertThrows(IOException.class, this::load);
        var failure = assertThrows(IOException.class, () -> start.player(A, "safe"));
        assertFalse(failure.getMessage().contains(folder.toString()));
        assertTrue(Files.isDirectory(file));
        assertTrue(start.effective().players().isEmpty());
        Files.move(file, folder.resolve("moved"));
        assertEquals(start.player(A, "safe").effective(), load().effective());
    }
}
