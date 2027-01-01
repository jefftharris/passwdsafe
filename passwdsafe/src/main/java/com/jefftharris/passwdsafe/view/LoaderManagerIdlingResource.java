/*
 * Copyright (©) 2026 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.view;

import androidx.annotation.Keep;
import androidx.loader.app.LoaderManager;
import androidx.test.espresso.IdlingResource;

/**
 * Test idling resource for a LoaderManager
 */
@Keep
public class LoaderManagerIdlingResource implements IdlingResource
{
    private volatile ResourceCallback itsResourceCallback;
    private volatile LoaderManager itsLoaderManager;

    public void setLoaderManager(LoaderManager lm)
    {
        itsLoaderManager = lm;
    }

    public void loadFinished()
    {
        if (itsResourceCallback != null) {
            itsResourceCallback.onTransitionToIdle();
        }
    }

    @Override
    public String getName()
    {
        return "LoaderManagerIdlingResource";
    }

    @Override
    public boolean isIdleNow()
    {
        return (itsLoaderManager == null) ||
               !itsLoaderManager.hasRunningLoaders();
    }

    @Override
    public void registerIdleTransitionCallback(ResourceCallback callback)
    {
        itsResourceCallback = callback;
    }
}
