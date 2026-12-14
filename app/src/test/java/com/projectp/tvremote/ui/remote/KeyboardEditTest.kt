package com.projectp.tvremote.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardEditTest {

    @Test
    fun nonEmptyChangeReplacesTvText() {
        assertEquals(KeyboardEdit.ReplaceText("h"), keyboardEdit("", "h"))
        assertEquals(KeyboardEdit.ReplaceText("hello"), keyboardEdit("hell", "hello"))
        assertEquals(KeyboardEdit.ReplaceText("hel"), keyboardEdit("hell", "hel"))
    }

    @Test
    fun clearingTheLastCharacterDeletesOnTv() {
        // The protocol cannot send an empty text, so the last character is removed with a delete key.
        assertEquals(KeyboardEdit.DeleteKeys(1), keyboardEdit("h", ""))
    }

    @Test
    fun clearingSeveralCharactersAtOnceDeletesEach() {
        assertEquals(KeyboardEdit.DeleteKeys(3), keyboardEdit("abc", ""))
    }

    @Test
    fun unchangedTextDoesNothing() {
        assertEquals(KeyboardEdit.None, keyboardEdit("abc", "abc"))
        assertEquals(KeyboardEdit.None, keyboardEdit("", ""))
    }
}
