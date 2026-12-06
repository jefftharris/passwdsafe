/*
 * Copyright (©) 2017-2026 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.view;

import android.content.Context;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.Html;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jefftharris.passwdsafe.R;
import com.jefftharris.passwdsafe.lib.view.AbstractTextWatcher;

public abstract class DialogValidator
{
    /**
     * DialogValidator for alert compat dialogs
     */
    public static class AlertCompatValidator extends DialogValidator
    {
        private final androidx.appcompat.app.AlertDialog itsDialog;

        /**
         * Constructor with a specific view and optional password fields
         */
        protected AlertCompatValidator(androidx.appcompat.app.AlertDialog dlg,
                                       View view, Context ctx)
        {
            super(view, ctx);
            itsDialog = dlg;
        }

        @Override
        protected final View getDoneButton()
        {
            return itsDialog.getButton(DialogInterface.BUTTON_POSITIVE);
        }

        @Override
        @Nullable
        protected final View getNeutralButton()
        {
            return itsDialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        }
    }

    private final Context itsContext;
    private final TextView itsErrorMsgView;
    private final String itsErrorFmt;
    private boolean itsIsPaused = false;
    private final TextWatcher itsTextWatcher = new AbstractTextWatcher()
    {
        public void afterTextChanged(Editable s)
        {
            validate();
        }
    };

    /**
     * Constructor with a specific view and optional password fields
     */
    private DialogValidator(@NonNull View view, Context ctx)
    {
        itsContext = ctx;
        itsErrorMsgView = view.findViewById(R.id.error_msg);
        itsErrorFmt = view.getResources().getString(R.string.error_msg);
    }


    public final void registerTextView(@NonNull TextView tv)
    {
        tv.addTextChangedListener(itsTextWatcher);
    }

    public void setPaused(boolean paused) {
        if (paused != itsIsPaused) {
            itsIsPaused = paused;
            validate();
        }
    }

    public void reset()
    {
        validate();
    }

    public final void validate()
    {
        if (itsIsPaused) {
            return;
        }

        String errorMsg = doValidation();
        boolean isError = (errorMsg != null);
        if (itsErrorMsgView != null) {
            if (!isError) {
                itsErrorMsgView.setVisibility(View.GONE);
            } else {
                itsErrorMsgView.setVisibility(View.VISIBLE);
                //noinspection deprecation
                itsErrorMsgView.setText(
                        Html.fromHtml(String.format(itsErrorFmt, errorMsg)));
            }
        }

        getDoneButton().setEnabled(!isError);

        var neutralButton = getNeutralButton();
        if (neutralButton != null) {
            neutralButton.setEnabled(doCheckNeutralEnabled(!isError));
        }
    }

    protected abstract View getDoneButton();

    @Nullable
    protected abstract View getNeutralButton();

    @Nullable
    protected String doValidation()
    {
        return null;
    }

    protected boolean doCheckNeutralEnabled(boolean valid)
    {
        return valid;
    }

    @NonNull
    protected final String getString(int id)
    {
        return itsContext.getString(id);
    }

    @NonNull
    protected final String getString(int id, Object... args)
    {
        return itsContext.getString(id, args);
    }

}
