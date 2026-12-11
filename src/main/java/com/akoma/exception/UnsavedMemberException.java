package com.akoma.exception;

/** An update was asked for a member that has never been saved, so it has no id yet. */
public class UnsavedMemberException extends IllegalArgumentException {

    public UnsavedMemberException(String fullName) {
        super("Only a saved member can be updated; " + fullName + " has no id yet");
    }
}
