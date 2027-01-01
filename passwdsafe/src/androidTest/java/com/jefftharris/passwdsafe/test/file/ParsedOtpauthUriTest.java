/*
 * Copyright (©) 2026 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.test.file;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jefftharris.passwdsafe.file.ParsedOtpauthUri;
import com.jefftharris.passwdsafe.file.Totp;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests for parsed otpauth URI
 */
public final class ParsedOtpauthUriTest
{
    private static final String SCHEME = "otpauth";
    private static final String HOST = "totp";
    private static final String ISSUER_LABEL = "Provider 1/1 Label";
    private static final String ACCT = "alice@passwdsafe.com";
    private static final String ISSUER = "Provider 1/1";
    private static final String SECRET_KEY =
            TotpTest.TEST_KEYS.get(Totp.Hash.SHA1);

    @Test
    public void testExamples() throws Exception
    {
        // From spec
        assertValid("otpauth://totp/Example?secret=PB4XU&issuer=example.com",
                    "example.com",
                    "Example",
                    "example.com",
                    "PB4XU");
        assertValid("otpauth://totp/Example%3Aalice?secret=PB4XU&issuer=example" +
                    ".com",
                    "Example",
                    "alice",
                    "example.com",
                    "PB4XU");

        // From google-authenticator
        // https://github.com/google/google-authenticator/wiki/Key-Uri-Format
        assertValid("otpauth://totp/Example:alice@google" +
                    ".com?secret=JBSWY3DPEHPK3PXP&issuer=Example",
                    "Example",
                    "alice@google.com",
                    "Example",
                    "JBSWY3DPEHPK3PXP");
        assertValid("otpauth://totp/ACME%20Co:john.doe@email" +
                    ".com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ&issuer=ACME" +
                    "%20Co&algorithm=SHA1&digits=6&period=30",
                    "ACME Co",
                    "john.doe@email.com",
                    "ACME Co",
                    "HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ");
    }

    @Test
    public void testScheme() throws Exception
    {
        for(var scheme : new String[]{"otpauth", "OTPAUTH", "OtPAutH"}) {
            assertValid(
                    buildUri(scheme, HOST, ISSUER_LABEL, ACCT, SECRET_KEY,
                             ISSUER),
                    ISSUER_LABEL, ACCT, ISSUER, SECRET_KEY);
        }
    }

    @Test
    public void testHost() throws Exception
    {
        for (var host: new String[]{"totp", "TOTP", "tOTp"}) {
            assertValid(
                    buildUri(SCHEME, host, ISSUER_LABEL, ACCT, SECRET_KEY,
                             ISSUER),
                    ISSUER_LABEL, ACCT, ISSUER, SECRET_KEY);
        }
    }

    @Test
    public void testLabel() throws Exception
    {
        assertValid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, SECRET_KEY,
                             null),
                    ISSUER_LABEL, ACCT, null, SECRET_KEY);
        assertValid(buildUri(SCHEME, HOST, "", ACCT, SECRET_KEY, ISSUER),
                    ISSUER, ACCT, ISSUER, SECRET_KEY);
        assertValid(buildUri(SCHEME, HOST, "", ACCT, SECRET_KEY, null),
                    null, ACCT, null, SECRET_KEY);
        assertValid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, SECRET_KEY,
                             ISSUER),
                    ISSUER_LABEL, ACCT, ISSUER, SECRET_KEY);
    }

    @Test
    public void testSecretKey() throws Exception
    {
        for (var secretKey: TotpTest.TEST_KEYS.values()) {
            assertValid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, secretKey,
                                 ISSUER),
                        ISSUER_LABEL, ACCT, ISSUER, secretKey);
        }
    }

    @Test
    public void testAlgorithm() throws Exception
    {
        for (var algo: append(Totp.Hash.values(), null)) {
            assertValid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, SECRET_KEY,
                                 ISSUER,
                                 (algo != null) ? algo.toString() : null, null,
                                 null), ISSUER_LABEL, ACCT, ISSUER, SECRET_KEY,
                        (algo != null) ? algo : Totp.Hash.SHA1,
                        Totp.DEFAULT_NUM_DIGITS, Totp.DEFAULT_TIME_STEP);
        }
    }

    @Test
    public void testDigits() throws Exception
    {
        for (var digits : new String[]{null, "6", "7", "8"}) {
            assertValid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, SECRET_KEY,
                                 ISSUER, null, digits, null), ISSUER_LABEL,
                        ACCT, ISSUER, SECRET_KEY, Totp.Hash.SHA1,
                        ((digits != null) ? Integer.parseInt(digits) :
                         Totp.DEFAULT_NUM_DIGITS), Totp.DEFAULT_TIME_STEP);
        }
    }

    @Test
    public void testPeriod() throws Exception
    {
        for (var period : new String[]{null, "30", "1", "60"}) {
            assertValid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, SECRET_KEY,
                                 ISSUER, null, null, period), ISSUER_LABEL,
                        ACCT, ISSUER, SECRET_KEY, Totp.Hash.SHA1,
                        Totp.DEFAULT_NUM_DIGITS,
                        ((period != null) ? Long.parseLong(period) :
                         Totp.DEFAULT_TIME_STEP));
        }
    }

    @Test
    public void testInvalidScheme()
    {
        for (var scheme: new String[]{"", "otp", "https"}) {
            assertInvalid(buildUri(scheme, HOST, ISSUER, ACCT, SECRET_KEY,
                                   ISSUER),
                          String.format("Invalid scheme: %s", scheme));
        }
    }

    @Test
    public void testInvalidHost()
    {
        for (var host: new String[]{"", "hotp", "otp"}) {
            assertInvalid(buildUri(SCHEME, host, ISSUER, ACCT, SECRET_KEY,
                                   ISSUER),
                          String.format("Invalid host: %s", host));
        }
    }

    @Test
    public void testInvalidLabel()
    {
        assertInvalid(buildUri(SCHEME, HOST, "foo:bar", ACCT, SECRET_KEY,
                               null),
                      String.format("Invalid account: bar:%s", ACCT));

        assertInvalid(buildUri(SCHEME, HOST, "", "", SECRET_KEY, null),
                      "Invalid label: ");
    }

    @Test
    public void testInvalidSecretKey()
    {
        assertInvalid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT, null, ISSUER),
                      "Missing secret");
    }

    @Test
    public void testInvalidAlgorithm()
    {
        for (var algo: new String[]{"", "SHA2", "sha1", "sha256", "sha512"}) {
            assertInvalid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT,
                                   SECRET_KEY, ISSUER, algo, null, null),
                          String.format("Invalid algorithm: %s", algo));
        }
    }

    @Test
    public void testInvalidDigits()
    {
        for (var digits: new String[]{"", "-1", "-6", "0", "1", "5", "9"}) {
            assertInvalid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT,
                                   SECRET_KEY, ISSUER, null, digits, null),
                          String.format("Invalid digits: %s", digits));
        }
    }

    @Test
    public void testInvalidPeriod()
    {
        for (var period: new String[]{"", "-30", "-1", "0"}) {
            assertInvalid(buildUri(SCHEME, HOST, ISSUER_LABEL, ACCT,
                                   SECRET_KEY, ISSUER, null, null, period),
                          String.format("Invalid period: %s", period));
        }
    }

    private static void assertValid(String uristr,
                                    String issuerLabel,
                                    String account,
                                    String issuer,
                                    String secretKey) throws Exception
    {
        assertValid(uristr, issuerLabel, account, issuer, secretKey,
                    Totp.Hash.SHA1,
                    Totp.DEFAULT_NUM_DIGITS, Totp.DEFAULT_TIME_STEP);
    }

    private static void assertValid(String uristr,
                                    String issuerLabel,
                                    String account,
                                    String issuer,
                                    String secretKey,
                                    @NonNull Totp.Hash algorithm,
                                    int digits,
                                    long period) throws Exception
    {
        Uri uri = Uri.parse(uristr);
        try (var parsedUri = ParsedOtpauthUri.fromUri(uri)) {
            assertEquals(issuerLabel, parsedUri.issuerLabel());
            assertEquals(account, parsedUri.account());
            assertEquals(issuer, parsedUri.issuer());

            var totp = parsedUri.totp().get();
            assertEquals(Totp.Status.OK, totp.getStatus());

            if ((algorithm == Totp.Hash.SHA1) &&
                (digits == Totp.DEFAULT_NUM_DIGITS) &&
                (period == Totp.DEFAULT_TIME_STEP)) {
                assertTrue(totp.isPwsafeCompat());
            } else {
                assertFalse(totp.isPwsafeCompat());
            }

            try (var totpSecretKey = totp.useSecretKey()) {
                assertTrue(totpSecretKey.get().equals(secretKey));
            }

            assertEquals(algorithm, totp.getHash());
            assertEquals(digits, totp.getNumDigits());
            assertEquals(period, totp.getTimeStep());
            assertEquals(Totp.T0, totp.getTimeStart());
        }
    }

    private static void assertInvalid(String uristr, String error)
    {
        try {
            Uri uri = Uri.parse(uristr);
            try (var ignored = ParsedOtpauthUri.fromUri(uri)) {
                fail();
            }
        } catch (Exception e) {
            assertEquals(Exception.class, e.getClass());
            assertEquals(error, e.getMessage());
        }
    }

    @NonNull
    private static String buildUri(@Nullable String scheme,
                                   @Nullable String host,
                                   @NonNull String issuer,
                                   @NonNull String account,
                                   @Nullable String secretKey,
                                   @Nullable String issuerParam)
    {
        return buildUri(scheme, host, issuer, account, secretKey, issuerParam,
                        null, null, null);
    }

    @NonNull
    private static String buildUri(@Nullable String scheme,
                                   @Nullable String host,
                                   @NonNull String issuer,
                                   @NonNull String account,
                                   @Nullable String secretKey,
                                   @Nullable String issuerParam,
                                   @Nullable String algorithmParam,
                                   @Nullable String digitsParam,
                                   @Nullable String periodParam)
    {
        var label = new StringBuilder();
        if (!TextUtils.isEmpty(issuer)) {
            label.append(issuer).append(":");
        }
        label.append(account);
        if (label.length() != 0) {
            label.insert(0, "/");
        }

        var builder = new Uri.Builder().scheme(scheme).authority(host)
                                       .path(label.toString());

        if (secretKey != null) {
            builder.appendQueryParameter("secret", secretKey);
        }

        if (issuerParam != null) {
            builder.appendQueryParameter("issuer", issuerParam);
        }

        if (algorithmParam != null) {
            builder.appendQueryParameter("algorithm", algorithmParam);
        }

        if (digitsParam != null) {
            builder.appendQueryParameter("digits", digitsParam);
        }

        if (periodParam != null) {
            builder.appendQueryParameter("period", periodParam);
        }

        return builder.toString();
    }

    @NonNull
    private static <T> T[] append(T[] array,
                                  @SuppressWarnings("SameParameterValue")
                                  T element)
    {
        T[] newarray = Arrays.copyOf(array, array.length + 1);
        newarray[array.length] = element;
        return newarray;
    }
}
