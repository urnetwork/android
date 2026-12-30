package com.bringyour.network.ui.bot.files.document;

import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowKeyCharacterMap;

/**
 * A letter pressed with Ctrl or Meta types nothing: a device's keys have no
 * character for it, where the test's own have the letter, so that a field
 * would take it before its shortcut.
 */
@Implements(KeyCharacterMap.class)
public class ShadowKeys extends ShadowKeyCharacterMap {
    @Implementation
    protected static char nativeGetCharacter(long ptr, int keyCode, int metaState) {
        if ((metaState & (KeyEvent.META_CTRL_ON | KeyEvent.META_META_ON)) != 0) return 0;
        return ShadowKeyCharacterMap.nativeGetCharacter(ptr, keyCode, metaState);
    }
}
