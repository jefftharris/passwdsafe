/*
 * Copyright (©) 2025-2026 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.test.file;

import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jefftharris.passwdsafe.file.PasswdFileData;
import com.jefftharris.passwdsafe.file.Totp;

import org.junit.Test;
import org.pwsafe.lib.UUID;
import org.pwsafe.lib.file.Owner;
import org.pwsafe.lib.file.PwsField;
import org.pwsafe.lib.file.PwsFieldTypeV3;
import org.pwsafe.lib.file.PwsFile;
import org.pwsafe.lib.file.PwsFileFactory;
import org.pwsafe.lib.file.PwsFileStorage;
import org.pwsafe.lib.file.PwsFileV3;
import org.pwsafe.lib.file.PwsPasswdUnicodeField;
import org.pwsafe.lib.file.PwsPassword;
import org.pwsafe.lib.file.PwsRecord;
import org.pwsafe.lib.file.PwsStringUnicodeField;
import org.pwsafe.lib.file.PwsTimeField;
import org.pwsafe.lib.file.PwsUUIDField;
import org.pwsafe.lib.file.PwsUnknownField;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Low-level tests for V3 files
 */
public class FileV3Test
{
    private interface RecordFieldCreator
    {
        void addFields(@NonNull PwsRecord rec, @NonNull PwsFile file);
    }

    private abstract static class LoadSaveTester implements AutoCloseable
    {
        protected V3FileInfo itsFileInfo;
        protected final TreeMap<UUID, RecInfo> itsRecs = new TreeMap<>();

        protected final void parseNewFileInfo(PwsFile file)
        {
            itsFileInfo = new V3FileInfo(file, getHdrTimeFormat());
            itsFileInfo.populateHeader();
        }

        protected PwsTimeField.Format getHdrTimeFormat()
        {
            return PwsTimeField.Format.DEFAULT;
        }
        protected abstract void populate(PwsFile file);

        protected final void verify(@NonNull PwsFile file)
        {
            assertTrue(file instanceof PwsFileV3);
            assertFalse(file.isReadOnly());

            itsFileInfo.verifyFileHeader(file);

            doVerify(file);
        }

        protected abstract void doVerify(PwsFile file);

        protected final void doVerifySingleRecord(@NonNull PwsFile file)
        {
            var testRec = getSingleRecord();
            assertEquals(1, file.getRecordCount());
            int idx = 0;
            var recIter = file.getRecords();
            while (recIter.hasNext()) {
                assertEquals(0, idx++);
                var rec = recIter.next();
                verifyFields(rec, testRec);
            }
        }

        @NonNull
        protected RecInfo createRecord(@NonNull PwsFile file,
                                       String title,
                                       String password,
                                       @Nullable
                                       RecordFieldCreator fieldCreator)
        {
            var rec = file.newRecord();
            rec.setField(new PwsStringUnicodeField(PwsFieldTypeV3.TITLE,
                                                   title));
            rec.setField(new PwsPasswdUnicodeField(PwsFieldTypeV3.PASSWORD,
                                                   password, file));
            if (fieldCreator != null) {
                fieldCreator.addFields(rec, file);
            }
            var recInfo = new RecInfo(rec, title, password);

            assertNotNull(recInfo.itsUuid);
            assertFalse(itsRecs.containsKey(recInfo.itsUuid));
            itsRecs.put(recInfo.itsUuid, recInfo);

            return recInfo;
        }

        @NonNull
        protected final RecInfo getSingleRecord()
        {
            var entry = itsRecs.firstEntry();
            assertNotNull(entry);
            var rec = entry.getValue();
            assertNotNull(rec);
            return rec;
        }

        @Override
        @CallSuper
        public void close()
        {
            for (var rec: itsRecs.values()) {
                rec.close();
            }
        }
    }

    private static class RecInfo
    {
        final PwsRecord itsRec;
        final UUID itsUuid;
        final Date itsCreation;
        final String itsTitle;
        final String itsPassword;
        final Owner<Totp> itsTotp;
        int itsUnknownField1 = -1;
        byte[] itsUnknownValue1 = null;
        int itsUnknownField2 = -1;
        byte[] itsUnknownValue2 = null;

        protected RecInfo(PwsRecord rec, String title, String password)
        {
            itsRec = rec;
            itsTitle = title;
            itsPassword = password;

            itsUuid = getUuid(rec);
            var creationDate = rec.getField(PwsFieldTypeV3.CREATION_TIME);
            assertNotNull(creationDate);
            itsCreation = (Date)creationDate.getValue();

            var twoFactorKey = rec.getField(PwsFieldTypeV3.TWO_FACTOR_KEY);
            itsTotp = PasswdFileData.getTotpFromFields(twoFactorKey);
        }

        protected static UUID getUuid(@NonNull PwsRecord rec)
        {
            var uuid = rec.getField(PwsFieldTypeV3.UUID);
            assertTrue(uuid instanceof PwsUUIDField);
            return (UUID)uuid.getValue();
        }

        protected void close()
        {
            if (itsTotp != null) {
                itsTotp.close();
            }
        }
    }

    @Test
    public void testEmpty() throws Exception
    {
        doTestLoadSave(new LoadSaveTester()
        {
            @Override
            public void populate(PwsFile file)
            {
            }

            @Override
            public void doVerify(PwsFile file)
            {
                verifyEmpty(file);
            }
        });
    }

    @Test
    public void testSimple() throws Exception
    {
        doTestLoadSave(new LoadSaveTester()
        {
            @Override
            public void populate(PwsFile file)
            {
                var rec = createRecord(file, "rec1", "recpass1", null);
                file.add(rec.itsRec);
            }

            @Override
            public void doVerify(PwsFile file)
            {
                doVerifySingleRecord(file);
            }
        });
    }

    @Test
    public void testSimpleMultiple() throws Exception
    {
        doTestLoadSave(new LoadSaveTester()
        {
            @Override
            public void populate(PwsFile file)
            {
                assertTrue(itsRecs.isEmpty());
                for (int i = 0; i < 100; ++i) {
                    var rec = createRecord(file, String.format("rec%d", i),
                                           String.format("recpass-%d", i),
                                           null);
                    file.add(rec.itsRec);
                }
            }

            @Override
            public void doVerify(PwsFile file)
            {
                assertEquals(100, file.getRecordCount());
                int idx = 0;
                TreeSet<UUID> verifyUuids = new TreeSet<>();
                var recIter = file.getRecords();
                while (recIter.hasNext()) {
                    assertTrue(idx++ < 100);
                    var rec = recIter.next();
                    var uuid = RecInfo.getUuid(rec);
                    var info = itsRecs.get(uuid);
                    assertNotNull(info);
                    verifyFields(rec, info);
                    verifyUuids.add(uuid);
                }

                assertEquals(itsRecs.keySet(), verifyUuids);
            }
        });
    }

    @Test
    public void testTotpDefaults() throws Exception
    {
        doTestLoadSave(new LoadSaveTester()
        {
            @Override
            public void populate(PwsFile file)
            {
                var recInfo =
                        createRecord(file, "rec1", "recpass1", (rec, file1) -> {
                            PwsPasswdUnicodeField twoFactorKey =
                                    new PwsPasswdUnicodeField(
                                            PwsFieldTypeV3.TWO_FACTOR_KEY,
                                            TotpTest.TEST_KEYS.get(
                                                    Totp.Hash.SHA1), file1);
                            rec.setField(twoFactorKey);

                        });

                assertNotNull(recInfo.itsTotp);
                TotpTest.assertTotps(TotpTest.EXP_SHA1_6, Totp.Hash.SHA1,
                                     6, recInfo.itsTotp.get());
                assertTrue(recInfo.itsTotp.get().isPwsafeCompat());

                file.add(recInfo.itsRec);
            }

            @Override
            public void doVerify(PwsFile file)
            {
                doVerifySingleRecord(file);
            }
        });
    }

    @Test
    public void testUnknown() throws Exception
    {
        doTestLoadSave(new LoadSaveTester()
        {
            @Override
            public void populate(PwsFile file)
            {
                var recInfo = createRecord(file, "rec1", "recpass1", null);

                recInfo.itsUnknownField1 = 0xf0;
                recInfo.itsUnknownValue1 =
                        new byte[]{0x00, 0x0f, (byte)0xf0, (byte)0xff};
                recInfo.itsRec.setField(
                        new PwsUnknownField(recInfo.itsUnknownField1,
                                            PwsFieldTypeV3.UNKNOWN,
                                            recInfo.itsUnknownValue1));

                recInfo.itsUnknownField2 = 0xf1;
                recInfo.itsUnknownValue2 =
                        new byte[]{(byte)0xff, (byte)0xf1, 0x7f, 0x55,
                                   (byte)0xaa};
                recInfo.itsRec.setField(
                        new PwsUnknownField(recInfo.itsUnknownField2,
                                            PwsFieldTypeV3.UNKNOWN,
                                            recInfo.itsUnknownValue2));

                itsFileInfo.populateUnknownHeader(0xe0,
                                                  recInfo.itsUnknownValue1,
                                                  0xe1,
                                                  recInfo.itsUnknownValue2);
                file.add(recInfo.itsRec);
            }

            @Override
            public void doVerify(PwsFile file)
            {
                doVerifySingleRecord(file);
            }
        });
    }

    @Test
    public void testHdrAsciiTime() throws Exception
    {
        doTestLoadSave(new LoadSaveTester()
        {
            @Override
            public PwsTimeField.Format getHdrTimeFormat()
            {
                return PwsTimeField.Format.ALLOW_HEADER_ASCII;
            }

            @Override
            public void populate(PwsFile file)
            {
            }

            @Override
            public void doVerify(PwsFile file)
            {
                verifyEmpty(file);
            }
        });
    }

    @NonNull
    public static PwsFile createFile(@NonNull File saveFile,
                                     @NonNull Owner<PwsPassword>.Param passwd)
            throws IOException
    {
        var file = new PwsFileV3();
        file.setStorage(
                new PwsFileStorage(saveFile.getAbsolutePath(), null));
        file.setPassphrase(passwd);
        return file;
    }

    private void doTestLoadSave(@NonNull LoadSaveTester tester)
            throws Exception
    {
        try (var ignoredClosingTester = tester) {
            var saveFile = File.createTempFile("test", ".psafe3");
            saveFile.deleteOnExit();
            try (Owner<PwsPassword> PASSWD = PwsPassword.create("test123")) {
                {
                    var file = createFile(saveFile, PASSWD.pass());
                    try {
                        tester.parseNewFileInfo(file);
                        verifyEmpty(file);
                        tester.populate(file);
                        tester.verify(file);
                        file.save();
                    } finally {
                        file.dispose();
                    }
                }

                {
                    var file =
                            PwsFileFactory.loadFile(saveFile.getAbsolutePath(),
                                                    PASSWD.pass());
                    try {
                        tester.verify(file);
                        file.save();
                    } finally {
                        file.dispose();
                    }
                }

                {
                    var file =
                            PwsFileFactory.loadFile(saveFile.getAbsolutePath(),
                                                    PASSWD.pass());
                    try {
                        tester.verify(file);
                    } finally {
                        file.dispose();
                    }
                }
            } finally {
                assertTrue(saveFile.delete());
            }
        }

        // Garbage-collect to help ensure finalizers are run for Owner
        Runtime.getRuntime().gc();
    }

    private static void verifyFields(@NonNull PwsRecord rec,
                                     @NonNull RecInfo info)
    {
        boolean uuidVerified = false;
        boolean titleVerified = false;
        boolean passwordVerified = false;
        boolean creationDateVerified = false;
        boolean totpVerified = false;
        boolean unknown1Verified = false;
        boolean unknown2Verified = false;

        PwsField twoFactorKeyField = null;

        var fieldIter = rec.getFields();
        while (fieldIter.hasNext()) {
            var fieldId = fieldIter.next();
            var field = rec.getField(fieldId);
            if (fieldId == PwsFieldTypeV3.UUID.getId()) {
                assertTrue(field instanceof PwsUUIDField);
                assertNotNull(info.itsUuid);
                assertEquals(info.itsUuid, field.getValue());
                uuidVerified = true;
            } else if (fieldId == PwsFieldTypeV3.TITLE.getId()) {
                assertTrue(field instanceof PwsStringUnicodeField);
                assertNotNull(info.itsTitle);
                assertEquals(info.itsTitle, field.getValue());
                titleVerified = true;
            } else if (fieldId == PwsFieldTypeV3.PASSWORD.getId()) {
                assertTrue(field instanceof PwsPasswdUnicodeField);
                assertNotNull(info.itsPassword);
                assertEquals(info.itsPassword, field.toString());
                passwordVerified = true;
            } else if (fieldId == PwsFieldTypeV3.CREATION_TIME.getId()) {
                assertTrue(field instanceof PwsTimeField);
                assertNotNull(info.itsCreation);
                assertEquals(info.itsCreation, field.getValue());
                creationDateVerified = true;
            } else if (fieldId == PwsFieldTypeV3.TWO_FACTOR_KEY.getId()) {
                assertTrue(field instanceof PwsPasswdUnicodeField);
                twoFactorKeyField = field;
            } else if ((info.itsUnknownField1 != -1) &&
                       (fieldId == info.itsUnknownField1)) {
                assertTrue(field instanceof PwsUnknownField);
                assertEquals(info.itsUnknownField1, field.getTypeId());
                assertNotNull(info.itsUnknownValue1);
                assertTrue(field.getValue() instanceof byte[]);
                var fieldVal = (byte[])field.getValue();
                assertArrayEquals(info.itsUnknownValue1, fieldVal);
                unknown1Verified = true;
            } else if ((info.itsUnknownField2 != -1) &&
                       (fieldId == info.itsUnknownField2)) {
                assertTrue(field instanceof PwsUnknownField);
                assertEquals(info.itsUnknownField2, field.getTypeId());
                assertNotNull(info.itsUnknownValue2);
                assertTrue(field.getValue() instanceof byte[]);
                var fieldVal = (byte[])field.getValue();
                assertArrayEquals(info.itsUnknownValue2, fieldVal);
                unknown2Verified = true;
            } else {
                fail();
            }
        }

        if (twoFactorKeyField != null) {
            try (var totp =
                         PasswdFileData.getTotpFromFields(twoFactorKeyField)) {
                assertNotNull(info.itsTotp);
                assertNotNull(totp);
                assertEquals(info.itsTotp.get(), totp.get());
                totpVerified = true;
            }
        } else if (info.itsTotp == null) {
            totpVerified = true;
        }

        assertTrue(uuidVerified);
        assertTrue(creationDateVerified);
        assertTrue(passwordVerified);
        assertTrue(titleVerified);
        assertTrue(totpVerified);
        assertEquals(info.itsUnknownField1 != -1, unknown1Verified);
        assertEquals(info.itsUnknownField2 != -1, unknown2Verified);
    }

    private static void verifyEmpty(@NonNull PwsFile file)
    {
        assertTrue(file instanceof PwsFileV3);
        assertFalse(file.isModified());
        assertFalse(file.isReadOnly());
        assertEquals(0, file.getRecordCount());

        var recIter = file.getRecords();
        while (recIter.hasNext()) {
            fail();
        }
    }
}
