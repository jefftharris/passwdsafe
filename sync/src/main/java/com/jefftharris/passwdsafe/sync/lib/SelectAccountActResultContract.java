/*
 * Copyright (©) 2027 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.sync.lib;

import android.accounts.AccountManager;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.common.AccountPicker;

/**
 * Activity contract to select an account
 */
public final class SelectAccountActResultContract
        extends ActivityResultContract<AccountPicker.AccountChooserOptions,
                                       String>
{
    @NonNull
    @Override
    public Intent createIntent(@NonNull Context context,
                               AccountPicker.AccountChooserOptions options)
    {
        return AccountPicker.newChooseAccountIntent(options);
    }

    @Override
    @Nullable
    public String parseResult(int resultCode, @Nullable Intent intent)
    {
        if ((intent == null) || (resultCode != Activity.RESULT_OK)) {
            return null;
        }

        var extras = intent.getExtras();
        return (extras != null) ?
               extras.getString(AccountManager.KEY_ACCOUNT_NAME) : null;
    }
}
