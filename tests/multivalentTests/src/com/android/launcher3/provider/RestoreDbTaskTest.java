/*
 * Copyright (C) 2019 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.provider;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP;
import static com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import android.app.backup.BackupManager;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.UserHandle;

import androidx.test.filters.SmallTest;

import com.android.launcher3.LauncherAppState;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherSettings;
import com.android.launcher3.LauncherSettings.Favorites;
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger;
import com.android.launcher3.model.ModelDbController;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.UserIconInfo;
import com.android.launcher3.util.rule.MockUsersRule;
import com.android.launcher3.util.rule.MockUsersRule.MockUser;
import com.android.users.UserType;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import platform.test.runner.parameterized.ParameterizedAndroidJunit4;
import platform.test.runner.parameterized.Parameters;

import java.util.Arrays;
import java.util.Collection;

/**
 * Tests for {@link RestoreDbTask}.
 * Runs all tests twice: once with {@link LegacyRestoreDbTaskWriteDao} and
 * once with {@link RestoreDbTaskWriteDao}.
 */
@SmallTest
@RunWith(ParameterizedAndroidJunit4.class)
public class RestoreDbTaskTest {

    /** Factory interface for creating IRestoreDbTaskWriteDao instances. */
    private interface DaoFactory {
        IRestoreDbTaskWriteDao create(SQLiteDatabase db, ModelDbController controller);
    }

    /** Provides parameters for the test, once for each DAO implementation. */
    @Parameters(name = "dao={0}")
    public static Collection<Object[]> data() {
        return Arrays.asList(new Object[][] {
                { "Legacy", (DaoFactory) (db, controller) -> new LegacyRestoreDbTaskWriteDao(db) },
                { "New", (DaoFactory) (db, controller) -> new RestoreDbTaskWriteDao(controller) }
        });
    }

    @Rule
    public final SandboxApplication mContext = new SandboxApplication().withModelDependency();
    @Rule public final MockUsersRule mMockUsers = new MockUsersRule(mContext);

    private final DaoFactory mDaoFactory;
    private RestoreStateManager mRestoreStateManager;
    private LauncherRestoreEventLogger mMockRestoreEventLogger;
    private SQLiteDatabase mDb;
    private ModelDbController mController;
    private IRestoreDbTaskWriteDao mDao;

    public RestoreDbTaskTest(String name, DaoFactory factory) {
        mDaoFactory = factory;
    }

    @Before
    public void setup() {
        mController = getModelDbController();
        mDb = mController.getDb();
        mRestoreStateManager = new RestoreStateManager(LauncherPrefs.get(mContext));
        mMockRestoreEventLogger = mock(LauncherRestoreEventLogger.class);
        mDao = mDaoFactory.create(mDb, mController);

       String dbName = mContext.getDatabasePath(Favorites.TABLE_NAME).getName();
       LauncherPrefs.get(mContext).putSync(LauncherPrefs.DB_FILE.to(dbName));
    }

    @After
    public void teardown() {
        if (mDb != null) {
            mDb.close();
        }
        mRestoreStateManager.removeRestoreFlagSync();
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 23)
    public void testGetProfileId() throws Exception {
        assertEquals(23, RestoreDbTask.Companion.getDefaultProfileId(mController.getTable()));
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    public void testMigrateProfileId() throws Exception {
        RestoreDbTask task = createRestoreTask(mock(BackupManager.class));
        // Add some mock data
        for (int i = 0; i < 5; i++) {
            ContentValues values = new ContentValues();
            values.put(Favorites._ID, i);
            values.put(Favorites.TITLE, "item " + i);
            mDb.insert(Favorites.TABLE_NAME, null, values);
        }
        // Verify item add
        assertEquals(5, getCount(mDb, "select * from favorites where profileId = 42"));

        task.migrateProfileId(mDb, 42, 33);

        // verify data migrated
        assertEquals(0, getCount(mDb, "select * from favorites where profileId = 42"));
        assertEquals(5, getCount(mDb, "select * from favorites where profileId = 33"));
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    public void testChangeDefaultColumn() throws Exception {
        RestoreDbTask task = createRestoreTask(mock(BackupManager.class));
        // Add some mock data
        for (int i = 0; i < 5; i++) {
            ContentValues values = new ContentValues();
            values.put(Favorites._ID, i);
            values.put(Favorites.TITLE, "item " + i);
            mDb.insert(Favorites.TABLE_NAME, null, values);
        }
        // Verify default column is 42
        assertEquals(5, getCount(mDb, "select * from favorites where profileId = 42"));

        task.changeDefaultColumn(mDb, 33);

        // Verify default value changed
        ContentValues values = new ContentValues();
        values.put(Favorites._ID, 100);
        values.put(Favorites.TITLE, "item 100");
        mDb.insert(Favorites.TABLE_NAME, null, values);
        assertEquals(1, getCount(mDb, "select * from favorites where profileId = 33"));
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 100)
    @MockUser(userType = UserType.WORK, userSerial = 200)
    public void testSanitizeDB_bothProfiles() throws Exception {
        UserHandle myUser = mMockUsers.findUser(UserIconInfo::isMain);
        UserHandle workUser = mMockUsers.findUser(UserIconInfo::isWork);

        long myProfileId = 100;
        long myProfileId_old = myProfileId + 1;
        long workProfileId = 200;
        long workProfileId_old = workProfileId + 3;

        BackupManager bm = spy(new BackupManager(mContext));
        doReturn(myUser).when(bm).getUserForAncestralSerialNumber(eq(myProfileId_old));
        doReturn(workUser).when(bm).getUserForAncestralSerialNumber(eq(workProfileId_old));

        addIconsBulk(mController, 10, 1, myProfileId_old);
        addIconsBulk(mController, 6, 2, workProfileId_old);
        assertEquals(10, getItemCountForProfile(mDb, myProfileId_old));
        assertEquals(6, getItemCountForProfile(mDb, workProfileId_old));

        RestoreDbTask task = createRestoreTask(bm);
        task.sanitizeDB(mDb);

        // All the data has been migrated to the new user ids
        assertEquals(0, getItemCountForProfile(mDb, myProfileId_old));
        assertEquals(0, getItemCountForProfile(mDb, workProfileId_old));
        assertEquals(10, getItemCountForProfile(mDb, myProfileId));
        assertEquals(6, getItemCountForProfile(mDb, workProfileId));
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 100)
    @MockUser(userType = UserType.WORK, userSerial = 200)
    public void testSanitizeDB_workItemsRemoved() throws Exception {
        UserHandle myUser = mMockUsers.findUser(UserIconInfo::isMain);

        long myProfileId = 100;
        long myProfileId_old = myProfileId + 1;
        long workProfileId = 200;
        long workProfileId_old = workProfileId + 3;

        BackupManager bm = spy(new BackupManager(mContext));
        doReturn(myUser).when(bm).getUserForAncestralSerialNumber(eq(myProfileId_old));
        // Work profile is not migrated
        doReturn(null).when(bm).getUserForAncestralSerialNumber(eq(workProfileId_old));

        addIconsBulk(mController, 10, 1, myProfileId_old);
        addIconsBulk(mController, 6, 2, workProfileId_old);
        assertEquals(10, getItemCountForProfile(mDb, myProfileId_old));
        assertEquals(6, getItemCountForProfile(mDb, workProfileId_old));

        RestoreDbTask task = createRestoreTask(bm);
        task.sanitizeDB(mDb);

        // All the data has been migrated to the new user ids
        assertEquals(0, getItemCountForProfile(mDb, myProfileId_old));
        assertEquals(0, getItemCountForProfile(mDb, workProfileId_old));
        assertEquals(10, getItemCountForProfile(mDb, myProfileId));
        assertEquals(10, getCount(mDb, "select * from favorites"));
    }

    private void addIconsBulk(ModelDbController controller,
            int count, int screen, long profileId) {
        int columns = LauncherAppState.getIDP(mContext).numColumns;
        String packageName = getInstrumentation().getContext().getPackageName();
        for (int i = 0; i < count; i++) {
            ContentValues values = new ContentValues();
            values.put(LauncherSettings.Favorites._ID, controller.generateNewItemId());
            values.put(LauncherSettings.Favorites.CONTAINER, CONTAINER_DESKTOP);
            values.put(LauncherSettings.Favorites.SCREEN, screen);
            values.put(LauncherSettings.Favorites.CELLX, i % columns);
            values.put(LauncherSettings.Favorites.CELLY, i / columns);
            values.put(LauncherSettings.Favorites.SPANX, 1);
            values.put(LauncherSettings.Favorites.SPANY, 1);
            values.put(LauncherSettings.Favorites.PROFILE_ID, profileId);
            values.put(LauncherSettings.Favorites.ITEM_TYPE, ITEM_TYPE_APPLICATION);
            values.put(LauncherSettings.Favorites.INTENT,
                    new Intent(Intent.ACTION_MAIN).setPackage(packageName).toUri(0));

            controller.insert(values);
        }
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    public void testRemoveScreenIdGaps_firstScreenEmpty() {
        runRemoveScreenIdGapsTest(
                new int[]{1, 2, 5, 6, 6, 7, 9, 9},
                new int[]{1, 2, 3, 4, 4, 5, 6, 6});
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    public void testRemoveScreenIdGaps_firstScreenOccupied() {
        runRemoveScreenIdGapsTest(
                new int[]{0, 2, 5, 6, 6, 7, 9, 9},
                new int[]{0, 1, 2, 3, 3, 4, 5, 5});
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    public void testRemoveScreenIdGaps_noGap() {
        runRemoveScreenIdGapsTest(
                new int[]{0, 1, 1, 2, 3, 3, 4, 5},
                new int[]{0, 1, 1, 2, 3, 3, 4, 5});
    }

    private void runRemoveScreenIdGapsTest(int[] screenIds, int[] expectedScreenIds) {
        // Add some mock data
        for (int i = 0; i < screenIds.length; i++) {
            ContentValues values = new ContentValues();
            values.put(Favorites._ID, i);
            values.put(Favorites.SCREEN, screenIds[i]);
            values.put(Favorites.CONTAINER, CONTAINER_DESKTOP);
            mDb.insert(Favorites.TABLE_NAME, null, values);
        }
        // Verify items are added
        assertEquals(screenIds.length,
                getCount(mDb, "select * from favorites where container = -100"));

        RestoreDbTask task = createRestoreTask(mock(BackupManager.class));
        task.removeScreenIdGaps(mDb);

        // verify screenId gaps removed
        int[] resultScreenIds = new int[screenIds.length];
        try (Cursor c = mDb.rawQuery(
                "select screen from favorites where container = -100 order by screen", null)) {
            int i = 0;
            while (c.moveToNext()) {
                resultScreenIds[i++] = c.getInt(0);
            }
        }

        assertArrayEquals(expectedScreenIds, resultScreenIds);
    }

    public int getItemCountForProfile(SQLiteDatabase db, long profileId) {
        return getCount(db, "select * from favorites where profileId = " + profileId);
    }

    private int getCount(SQLiteDatabase db, String sql) {
        try (Cursor c = db.rawQuery(sql, null)) {
            return c.getCount();
        }
    }

    private ModelDbController getModelDbController() {
        return mContext.getAppComponent().getTestableModelState().dbController;
    }

    private RestoreDbTask createRestoreTask(BackupManager bm) {
        return new RestoreDbTask(
            mContext,
            mMockRestoreEventLogger,
            mRestoreStateManager,
            bm,
            mDao,
            mController
        );
    }
}
