/*
 * Copyright (©) 2017-2027 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.sync.gdrive;

import android.accounts.Account;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.util.Pair;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.PreferenceManager;

import com.google.android.gms.auth.GoogleAuthException;
import com.google.android.gms.auth.GoogleAuthUtil;
import com.google.android.gms.auth.UserRecoverableAuthException;
import com.google.android.gms.auth.UserRecoverableNotifiedException;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.auth.api.identity.RevokeAccessRequest;
import com.google.android.gms.common.AccountPicker;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.TaskExecutors;
import com.google.api.client.googleapis.extensions.android.accounts.GoogleAccountManager;
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential;
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAuthIOException;
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.ExponentialBackOff;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.DriveScopes;
import com.jefftharris.passwdsafe.lib.ActContext;
import com.jefftharris.passwdsafe.lib.ObjectHolder;
import com.jefftharris.passwdsafe.lib.PasswdSafeContract;
import com.jefftharris.passwdsafe.lib.PasswdSafeUtil;
import com.jefftharris.passwdsafe.lib.ProviderType;
import com.jefftharris.passwdsafe.sync.R;
import com.jefftharris.passwdsafe.sync.SyncApp;
import com.jefftharris.passwdsafe.sync.SyncUpdateHandler;
import com.jefftharris.passwdsafe.sync.lib.AbstractSyncTimerProvider;
import com.jefftharris.passwdsafe.sync.lib.DbProvider;
import com.jefftharris.passwdsafe.sync.lib.NewAccountTask;
import com.jefftharris.passwdsafe.sync.lib.NotifUtils;
import com.jefftharris.passwdsafe.sync.lib.Preferences;
import com.jefftharris.passwdsafe.sync.lib.SelectAccountActResultContract;
import com.jefftharris.passwdsafe.sync.lib.SyncConnectivityResult;
import com.jefftharris.passwdsafe.sync.lib.SyncDb;
import com.jefftharris.passwdsafe.sync.lib.SyncLogRecord;

import org.jetbrains.annotations.Contract;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

import static java.util.Objects.requireNonNull;

/**
 * The GDriveProvider class encapsulates Google Drive
 */
public class GDriveProvider extends AbstractSyncTimerProvider
{
    public static final String ABOUT_FIELDS = "user";
    public static final String FILE_FIELDS =
            "id,name,mimeType,trashed,fileExtension,modifiedTime," +
            "md5Checksum,parents";
    public static final String FOLDER_MIME =
            "application/vnd.google-apps.folder";

    private static final String PREF_ACCOUNT_NAME = "gdriveAccountName";
    private static final String PREF_MIGRATION = "gdriveMigration";

    private static final int MIGRATION_V3API = 1;
    private static final int MIGRATION_SERVICE = 2;

    private static final HttpTransport HTTP_TRANSPORT = new NetHttpTransport();
    private static final JsonFactory JSON_FACTORY =
            GsonFactory.getDefaultInstance();
    private static final Executor TASK_COMPLETION_EXECUTOR =
            TaskExecutors.MAIN_THREAD;

    private static final String TAG = "GDriveProvider";

    private String itsAccountName;
    private String itsPendingAccountName;
    private ActivityFields itsActFields;

    /** Constructor */
    public GDriveProvider(Context ctx)
    {
        super(ProviderType.GDRIVE, ctx, TAG);
    }


    @Override
    public void init(@Nullable DbProvider dbProvider)
    {
        super.init(dbProvider);
        int migration = checkMigration();
        updateAcct();
        checkMigrationWithAcct(migration, dbProvider);
    }

    @Override
    public void onActCreated(@NonNull ActivityListener act)
    {
        itsActFields = new ActivityFields(act);
    }

    @Override
    public void startAccountLink(FragmentActivity activity, int requestCode)
    {
        Account selAccount = null;
        boolean alwaysPrompt = true;
        if (hasAcctName()) {
            // Reauthorization, select the current account
            NotifUtils.cancelNotif(NotifUtils.Type.DRIVE_REAUTH_REQUIRED,
                                   getContext());
            selAccount = new Account(itsAccountName,
                                     GoogleAuthUtil.GOOGLE_ACCOUNT_TYPE);
            alwaysPrompt = false;
        }

        itsPendingAccountName = null;
        var accountOptions = new AccountPicker.AccountChooserOptions.Builder()
                .setSelectedAccount(selAccount)
                .setAllowableAccountsTypes(
                        List.of(GoogleAuthUtil.GOOGLE_ACCOUNT_TYPE))
                .setAlwaysShowAccountPicker(alwaysPrompt)
                .build();
        try {
            requireNonNull(itsActFields).itsSelectAcctLauncher.launch(
                    accountOptions);
        } catch (Exception e) {
            String msg = getContext().getString(
                    R.string.google_acct_not_available);
            PasswdSafeUtil.showError(msg, TAG, e, new ActContext(activity));
        }
    }

    @Nullable
    @Override
    public NewAccountTask<? extends AbstractSyncTimerProvider>
    finishAccountLink(FragmentActivity activity,
                      int activityRequestCode,
                      int activityResult,
                      Intent activityData,
                      Uri acctProviderUri)
    {
        return null;
    }

    @Override
    public void unlinkAccount()
    {
        Account acct = getAccount(itsAccountName);
        setAcctName(null);
        updateAcct();
        if (acct != null) {
            try {
                Context ctx = getContext();
                GoogleAccountCredential credential = getAcctCredential(ctx);
                String token = GoogleAuthUtil.getTokenWithNotification(
                        ctx, acct, credential.getScope(), new Bundle());
                PasswdSafeUtil.dbginfo(TAG, "Remove token for %s", acct.name);
                GoogleAuthUtil.clearToken(ctx, token);

                revokeAccessForUnlinkAsync(acct);
            } catch (Exception e) {
                PasswdSafeUtil.dbginfo(TAG, e, "No auth token for %s",
                                       acct.name);
            }
        }
    }

    @Override
    public synchronized boolean isAccountAuthorized()
    {
        return hasAcctName() && (getAccount(itsAccountName) != null);
    }

    @Override
    public Account getAccount(String acctName)
    {
        GoogleAccountManager acctMgr = new GoogleAccountManager(getContext());
        return acctMgr.getAccountByName(acctName);
    }

    @Override
    public void checkProviderAdd(SQLiteDatabase db)
    {
    }

    @Override
    public void cleanupOnDelete()
    {
        if (!isPendingAdd()) {
            unlinkAccount();
        }
    }

    @Override
    protected String getAccountUserId()
    {
        return itsAccountName;
    }

    @Override
    public synchronized void requestSync(boolean manual)
    {
        boolean authorized = isAccountAuthorized();
        PasswdSafeUtil.dbginfo(TAG, "requestSync authorized %b, manual %b",
                               authorized, manual);
        if (authorized) {
            doRequestSync(manual);
        } else {
            checkReauthRequired();
        }
    }

    @Override
    public SyncConnectivityResult checkSyncConnectivity(Account acct)
            throws Exception
    {
        final ObjectHolder<SyncConnectivityResult> connResult =
                new ObjectHolder<>();
        useDriveService(acct, drive -> {
            String displayName = GDriveSyncer.getDisplayName(drive);
            connResult.set(new SyncConnectivityResult(displayName));
            return SyncUpdateHandler.GDriveState.OK;
        });
        return connResult.get();
    }

    @Override
    public void sync(Account acct, final DbProvider provider,
                     final SyncConnectivityResult connResult,
                     final SyncLogRecord logrec) throws Exception
    {
        useDriveService(acct, drive -> {
            GDriveSyncer sync = new GDriveSyncer(
                    drive, provider, connResult, logrec, getContext());
            sync.sync();
            return sync.getSyncState();
        });
    }

    private void onSelectAcctActivityComplete(@Nullable String accountName)
    {
        Log.i(TAG, "Selected initial account: " + accountName);
        if (TextUtils.isEmpty(accountName)) {
            return;
        }

        itsPendingAccountName = accountName;
        startAuthorization();
    }

    private void startAuthorization()
    {
        var authRequest = AuthorizationRequest.builder()
                .setRequestedScopes(createScopes())
                .setAccount(getAccount(itsPendingAccountName))
                .build();

        Identity.getAuthorizationClient(getContext())
                .authorize(authRequest)
                .addOnSuccessListener(this::onAuthorizationSuccess)
                .addOnFailureListener(
                        e -> Log.e(TAG, "Authorization failure", e));
    }

    private void onAuthorizationSuccess(@NonNull AuthorizationResult authResult)
    {
        PasswdSafeUtil.dbginfo(TAG, "Authorization resolution: %b",
                               authResult.hasResolution());
        if (authResult.hasResolution()) {
            var pendingIntent = authResult.getPendingIntent();
            if (pendingIntent == null) {
                Log.e(TAG, "No authorization resolution intent");
                return;
            }

            if (itsActFields != null) {
                itsActFields.itsAuthorizeLauncher.launch(
                        new IntentSenderRequest.Builder(
                                pendingIntent.getIntentSender()).build());
            }
        } else {
            PasswdSafeUtil.dbginfo(TAG, "Already authenticated");
            authorizationComplete();
        }
    }

    private void onAuthorizationActivityComplete(
            @NonNull ActivityResult activityResult)
    {
        if (activityResult.getResultCode() != Activity.RESULT_OK) {
            return;
        }

        try {
            var authResult =
                    Identity.getAuthorizationClient(getContext())
                            .getAuthorizationResultFromIntent(
                                    activityResult.getData());
            PasswdSafeUtil.dbginfo(TAG, "Authorization success scopes: %s",
                                   authResult.getGrantedScopes());
            authorizationComplete();
        } catch (ApiException e) {
            Log.e(TAG, "Authorization activity result failure", e);
        }
    }

    private void authorizationComplete()
    {
        String accountName = itsPendingAccountName;
        itsPendingAccountName = null;
        Log.i(TAG, "Selected account: " + accountName);
        if (TextUtils.isEmpty(accountName) || (itsActFields == null)) {
            return;
        }

        // Re-authorization, don't trigger a new account
        if (TextUtils.equals(accountName, itsAccountName)) {
            requestSync(false);
            return;
        }

        setAcctName(accountName);
        updateAcct();

        itsActFields.itsActivity.startNewAccountTask(
                new NewAccountTask<>(null, accountName, this, false,
                                     getContext(), TAG));
    }

    private void revokeAccessForUnlinkAsync(Account acct)
    {
        var revokeRequest = RevokeAccessRequest.builder()
                .setAccount(acct)
                .setScopes(createScopes())
                .build();
        Identity.getAuthorizationClient(getContext())
                .revokeAccess(revokeRequest)
                .addOnSuccessListener(
                        result -> PasswdSafeUtil.dbginfo(
                                TAG, "Revoke complete"))
                .addOnFailureListener(
                        e -> Log.e(TAG, "Revocation failure", e))
                .continueWith(TASK_COMPLETION_EXECUTOR, task -> {
                    clearCredentialsForUnlinkAsync();
                    //noinspection ReturnOfNull
                    return null;
                });
    }

    private void clearCredentialsForUnlinkAsync()
    {
        var clearRequest = new ClearCredentialStateRequest();
        var credmgr = CredentialManager.create(getContext());
        final var clearCb =
                new CredentialManagerCallback<Void, ClearCredentialException>()
                {
                    @Override
                    public void onResult(Void unused)
                    {
                        PasswdSafeUtil.dbginfo(TAG, "Clear credential success");
                    }

                    @Override
                    public void onError(@NonNull ClearCredentialException e)
                    {
                        PasswdSafeUtil.dbginfo(TAG, e,
                                               "Clear credential failed");
                    }
                };
        credmgr.clearCredentialStateAsync(clearRequest, null,
                                          TASK_COMPLETION_EXECUTOR, clearCb);
    }

    /**
     * Interface for users of the Drive service
     */
    private interface DriveUser
    {
        /**
         * Callback to use the drive
         */
        SyncUpdateHandler.GDriveState useDrive(Drive drive) throws Exception;
    }

    /**
     * Use the drive service
     */
    private void useDriveService(Account acct, DriveUser user) throws Exception
    {
        Context ctx = getContext();
        Pair<Drive, String> driveService = getDriveService(acct, ctx);
        SyncUpdateHandler.GDriveState syncState =
                SyncUpdateHandler.GDriveState.OK;
        try {
            if (driveService.first != null) {
                syncState = user.useDrive(driveService.first);
            } else {
                syncState = SyncUpdateHandler.GDriveState.AUTH_REQUIRED;
            }
        } catch (UserRecoverableAuthIOException e) {
            PasswdSafeUtil.dbginfo(TAG, e, "Recoverable google auth error");
            GoogleAuthUtil.clearToken(ctx, driveService.second);
            syncState = SyncUpdateHandler.GDriveState.AUTH_REQUIRED;
        } catch (GoogleAuthIOException e) {
            Log.e(TAG, "Google auth error", e);
            GoogleAuthUtil.clearToken(ctx, driveService.second);
            throw e;
        } finally {
            SyncApp.get(ctx).updateGDriveSyncState(syncState);
        }
    }

    /**
     * Set the account name
     */
    private synchronized void setAcctName(String acctName)
    {
        PasswdSafeUtil.dbginfo(TAG, "setAcctName %s", acctName);
        SharedPreferences prefs =
                PreferenceManager.getDefaultSharedPreferences(getContext());
        prefs.edit().putString(PREF_ACCOUNT_NAME, acctName).apply();
    }

    /**
     * Is an account name set
     */
    private synchronized boolean hasAcctName()
    {
        return !TextUtils.isEmpty(itsAccountName);
    }

    /**
     * Update the account from saved authentication information
     */
    private synchronized void updateAcct()
    {
        SharedPreferences prefs =
                PreferenceManager.getDefaultSharedPreferences(getContext());
        itsAccountName = prefs.getString(PREF_ACCOUNT_NAME, null);
        if (isAccountAuthorized()) {
            try {
                updateProviderSyncFreq(itsAccountName);
            } catch (Exception e) {
                Log.e(TAG, "updateAcct failure", e);
            }
        } else if (!checkReauthRequired()) {
            updateSyncFreq(null, 0);
        } else {
            requestSync(false);
        }
    }

    /**
     * Check for whether an account has been selected but is no longer returned
     * by the system.  If so, request a reauthorization.
     */
    private boolean checkReauthRequired()
    {
        if (!hasAcctName()) {
            return false;
        }
        Context ctx = getContext();
        NotifUtils.showNotif(NotifUtils.Type.DRIVE_REAUTH_REQUIRED, ctx);
        SyncApp.get(ctx).updateGDriveSyncState(
                SyncUpdateHandler.GDriveState.AUTH_REQUIRED);
        return true;
    }

    /**
     * Check whether any migrations are needed
     */
    private int checkMigration()
    {
        SharedPreferences prefs =
                PreferenceManager.getDefaultSharedPreferences(getContext());
        int migration = prefs.getInt(PREF_MIGRATION, 0);

        if (migration < MIGRATION_V3API) {
            // Set the account name from the db provider
            try {
                SyncDb.useDb((SyncDb.DbUser<Void>)db -> {
                    for (DbProvider provider: SyncDb.getProviders(db)) {
                        if (provider.itsType == ProviderType.GDRIVE) {
                            setAcctName(provider.itsAcct);
                        }
                    }
                    return null;
                });
            } catch (Exception e) {
                Log.e(TAG, "Error migrating account", e);
            }

            prefs.edit().putInt(PREF_MIGRATION, MIGRATION_V3API).apply();
        }

        return migration;
    }

    /**
     * Check whether any migrations are needed after the account is available
     */
    private void checkMigrationWithAcct(int migration,
                                        @Nullable DbProvider dbProvider)
    {
        if (migration < MIGRATION_SERVICE) {
            // If there was a previous account, remove the automatic sync
            // from the sync service
            if (hasAcctName()) {
                try {
                    Account acct = new Account(
                            itsAccountName, GoogleAuthUtil.GOOGLE_ACCOUNT_TYPE);
                    ContentResolver.removePeriodicSync(
                            acct, PasswdSafeContract.AUTHORITY, new Bundle());
                    ContentResolver.setSyncAutomatically(
                            acct, PasswdSafeContract.AUTHORITY, false);
                } catch (Exception e) {
                    Log.e(TAG, "Error removing sync service", e);
                }
            }

            SharedPreferences prefs =
                    PreferenceManager.getDefaultSharedPreferences(getContext());
            prefs.edit().putInt(PREF_MIGRATION, MIGRATION_SERVICE).apply();
        }

        if (dbProvider != null) {
            Context ctx = getContext();
            SharedPreferences prefs = Preferences.getSharedPrefs(ctx);
            if (Preferences.getShowGDriveFileMigrationPref(prefs)) {
                NotifUtils.showNotif(NotifUtils.Type.DRIVE_FILE_MIGRATION,
                                     ctx);
            }
        }
    }

    /** Get the Google account credential */
    @NonNull
    @Contract("_ -> new")
    private static GoogleAccountCredential getAcctCredential(
            @NonNull Context ctx)
    {
        return GoogleAccountCredential.usingOAuth2(
                ctx.getApplicationContext(),
                Collections.singletonList(DriveScopes.DRIVE_FILE));
    }

    /**
     * Retrieve an authorized service object to send requests to the Google
     * Drive API. On failure to retrieve an access token, a notification is
     * sent to the user requesting that authorization be granted for the
     * {@code https://www.googleapis.com/auth/drive} scope.
     *
     * @return An authorized service object and its auth token.
     */
    @NonNull
    @Contract("_, _ -> new")
    private static Pair<Drive, String> getDriveService(Account acct,
                                                       Context ctx)
    {
        Drive drive = null;
        String token = null;
        try {
            GoogleAccountCredential credential = getAcctCredential(ctx);
            credential.setBackOff(new ExponentialBackOff());
            credential.setSelectedAccountName(acct.name);

            token = GoogleAuthUtil.getToken(ctx, acct, credential.getScope());

            Drive.Builder builder = new Drive.Builder(
                    HTTP_TRANSPORT, JSON_FACTORY, credential);
            builder.setApplicationName(ctx.getString(R.string.app_name));
            drive = builder.build();
        } catch (UserRecoverableAuthException e) {
            PasswdSafeUtil.dbginfo(TAG, e, "Recoverable auth exception");
            NotifUtils.showNotif(NotifUtils.Type.DRIVE_REAUTH_REQUIRED, ctx);
        } catch (UserRecoverableNotifiedException e) {
            // User notified
            PasswdSafeUtil.dbginfo(TAG, e, "User notified auth exception");
        } catch (GoogleAuthException e) {
            // Unrecoverable
            Log.e(TAG, "Unrecoverable auth exception", e);
        }
        catch (IOException e) {
            // Transient
            PasswdSafeUtil.dbginfo(TAG, e, "Transient error");
        } catch (Exception e) {
            Log.e(TAG, "Token exception", e);
        }
        return new Pair<>(drive, token);
    }

    @NonNull
    private static List<Scope> createScopes()
    {
        return Collections.singletonList(new Scope(DriveScopes.DRIVE_FILE));
    }

    /**
     * Provider fields present while the main activity is created
     */
    private final class ActivityFields implements DefaultLifecycleObserver
    {
        private final ActivityResultLauncher<AccountPicker.AccountChooserOptions>
                itsSelectAcctLauncher;
        private final ActivityResultLauncher<IntentSenderRequest>
                itsAuthorizeLauncher;
        private final ActivityListener itsActivity;

        private ActivityFields(@NonNull ActivityListener act)
        {
            itsActivity = act;
            itsSelectAcctLauncher = act.registerForActivityResult(
                    new SelectAccountActResultContract(),
                    GDriveProvider.this::onSelectAcctActivityComplete);
            itsAuthorizeLauncher = act.registerForActivityResult(
                    new ActivityResultContracts.StartIntentSenderForResult(),
                    GDriveProvider.this::onAuthorizationActivityComplete);

            act.addLifecycleObserver(this);
        }

        @Override
        public void onDestroy(@NonNull LifecycleOwner owner)
        {
            PasswdSafeUtil.dbginfo(TAG, "ActivityFields.onDestroy");
            itsActFields = null;
        }
    }
}
