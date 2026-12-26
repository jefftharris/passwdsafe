/*
 * Copyright (©) 2026 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.file;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.jetbrains.annotations.Contract;
import org.pwsafe.lib.file.Owner;
import org.pwsafe.lib.file.PwsPassword;

/**
 * Parsed otpauth URI.  Defined at
 * <a href="https://andesco.github.io/otpauth-uri/draft-andesco-otpauth-uri.html">URI scheme</a>
 */
public record ParsedOtpauthUri(
        @NonNull
        Owner<Totp> totp,
        @Nullable
        String issuerLabel,
        @NonNull
        String account,
        @Nullable
        String issuer) implements AutoCloseable
{
    @NonNull
    @Contract("_ -> new")
    public static ParsedOtpauthUri fromUri(@NonNull Uri scanUri)
            throws Exception
    {
        var scheme = scanUri.getScheme();
        if (!"otpauth".equalsIgnoreCase(scheme)) {
            throw new Exception(String.format("Invalid scheme: %s", scheme));
        }

        var host = scanUri.getHost();
        if (!"totp".equalsIgnoreCase(host)) {
            throw new Exception(String.format("Invalid host: %s", host));
        }

        var label = scanUri.getPath();
        if ((label == null) || label.isEmpty() || (label.charAt(0) != '/')) {
            throw new Exception(String.format("Invalid label: %s", label));
        }
        label = label.substring(1);

        String account;
        String issuerLabel;
        int pos = label.indexOf(':');
        if (pos != -1) {
            account = label.substring(pos + 1).trim();
            issuerLabel = label.substring(0, pos).trim();
        } else {
            account = label.trim();
            issuerLabel = null;
        }
        if (account.indexOf(':') != -1) {
            throw new Exception(
                    String.format("Invalid account: %s", account));
        }

        var algorithmParam = scanUri.getQueryParameter("algorithm");
        var algorithm = Totp.Hash.SHA1;
        if (algorithmParam != null) {
            if ("SHA256".equals(algorithmParam)) {
                algorithm = Totp.Hash.SHA256;
            } else if ("SHA512".equals(algorithmParam)) {
                algorithm = Totp.Hash.SHA512;
            } else if (!"SHA1".equals(algorithmParam)) {
                throw new Exception(String.format("Invalid algorithm: %s",
                                                  algorithmParam));
            }
        }

        var digitsParam = scanUri.getQueryParameter("digits");
        int digits = Totp.DEFAULT_NUM_DIGITS;
        if (digitsParam != null) {
            if ("8".equals(digitsParam)) {
                digits = 8;
            } else if("7".equals(digitsParam)) {
                digits = 7;
            } else if (!"6".equals(digitsParam)) {
                throw new Exception(String.format("Invalid digits: %s",
                                                  digitsParam));
            }
        }

        var periodParam = scanUri.getQueryParameter("period");
        long period = Totp.DEFAULT_TIME_STEP;
        if (periodParam != null) {
            boolean valid = false;
            try {
                period = Long.parseLong(periodParam, 10);
                valid = (period > 0);
            } catch (Exception ignored) {
            }
            if (!valid) {
                throw new Exception(
                        String.format("Invalid period: %s", periodParam));
            }
        }

        var issuer = scanUri.getQueryParameter("issuer");
        if (issuerLabel == null) {
            issuerLabel = issuer;
        }

        var secretParam = scanUri.getQueryParameter("secret");
        if (secretParam == null) {
            throw new Exception("Missing secret");
        }

        try (var secret = PwsPassword.create(secretParam.toCharArray())) {
            return new ParsedOtpauthUri(new Owner<>(
                    new Totp(secret.pass(), algorithm, digits, period,
                             Totp.T0)), issuerLabel, account, issuer);
        }
    }

    @Override
    public void close() throws Exception
    {
        totp.close();
    }
}
