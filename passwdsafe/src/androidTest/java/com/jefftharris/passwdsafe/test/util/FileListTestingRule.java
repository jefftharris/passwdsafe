/*
 * Copyright (©) 2026 Jeff Harris <jefftharris@gmail.com>
 * All rights reserved. Use of the code is allowed under the
 * Artistic License 2.0 terms, as specified in the LICENSE file
 * distributed with this code, or available from
 * http://www.opensource.org/licenses/artistic-license-2.0.php
 */
package com.jefftharris.passwdsafe.test.util;

import androidx.test.espresso.IdlingRegistry;

import com.jefftharris.passwdsafe.FileListFragment;
import com.jefftharris.passwdsafe.view.LoaderManagerIdlingResource;

import org.junit.rules.ExternalResource;

/**
 * Testing rule to set test mode on FileListFragment
 */
public final class FileListTestingRule extends ExternalResource
{
    private final LoaderManagerIdlingResource itsIdleRsrc =
            new LoaderManagerIdlingResource();

    @Override
    protected void before()
    {
        IdlingRegistry.getInstance().register(itsIdleRsrc);
        FileListFragment.setTesting(itsIdleRsrc);
    }

    @Override
    protected void after()
    {
        FileListFragment.setTesting(null);
        IdlingRegistry.getInstance().unregister(itsIdleRsrc);
    }
}
