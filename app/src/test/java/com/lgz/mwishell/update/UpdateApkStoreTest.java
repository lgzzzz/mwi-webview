package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class UpdateApkStoreTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static void write(File file, String content) throws IOException {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void namesFilesByVersionInsideUpdatesDirectory() {
        File root = new File(temporaryFolder.getRoot(), "updates");
        UpdateApkStore store = new UpdateApkStore(root);
        assertEquals(root, store.directory());
        assertEquals(new File(root, "mwi-shell-16.apk"), store.apkFile(16));
        assertEquals(new File(root, "mwi-shell-16.apk.part"), store.partFile(16));
    }

    @Test
    public void prepareCreatesDirectoryAndFailsWhenPathIsAFile() throws Exception {
        File root = new File(temporaryFolder.getRoot(), "updates");
        UpdateApkStore store = new UpdateApkStore(root);
        assertFalse(root.exists());
        assertTrue(store.prepare());
        assertTrue(root.isDirectory());

        File notDirectory = temporaryFolder.newFile("plain-file");
        assertFalse(new UpdateApkStore(notDirectory).prepare());
    }

    @Test
    public void cleanupExceptKeepsOnlyTheRequestedVersionAndForeignFiles() throws Exception {
        File root = temporaryFolder.newFolder("updates");
        UpdateApkStore store = new UpdateApkStore(root);
        File keepApk = store.apkFile(16);
        File keepPart = store.partFile(16);
        File oldApk = store.apkFile(15);
        File oldPart = store.partFile(15);
        File foreign = new File(root, "unrelated.txt");
        File foreignTwo = new File(root, "mwi-shell-16.apk.backup");
        for (File file : new File[]{keepApk, keepPart, oldApk, oldPart, foreign, foreignTwo}) {
            write(file, "x");
        }
        store.cleanupExcept(16);
        assertTrue(keepApk.exists());
        assertTrue(keepPart.exists());
        assertFalse(oldApk.exists());
        assertFalse(oldPart.exists());
        assertTrue(foreign.exists());
        assertTrue(foreignTwo.exists());
    }

    @Test
    public void deleteVersionAndClearRemoveOnlyUpdaterFiles() throws Exception {
        File root = temporaryFolder.newFolder("updates");
        UpdateApkStore store = new UpdateApkStore(root);
        File apk16 = store.apkFile(16);
        File part16 = store.partFile(16);
        File apk17 = store.apkFile(17);
        File part17 = store.partFile(17);
        File foreign = new File(root, "unrelated.txt");
        for (File file : new File[]{apk16, part16, apk17, part17, foreign}) {
            write(file, "x");
        }
        store.deleteVersion(16);
        assertFalse(apk16.exists());
        assertFalse(part16.exists());
        assertTrue(apk17.exists());
        assertTrue(part17.exists());
        store.clear();
        assertFalse(apk17.exists());
        assertFalse(part17.exists());
        assertTrue(foreign.exists());
        // Missing directories and repeated calls are harmless.
        new UpdateApkStore(new File(temporaryFolder.getRoot(), "missing")).clear();
        store.clear();
    }
}
