package com.lgz.mwishell.update;

/** The remote update.json failed schema or value validation. */
public final class UpdateManifestException extends UpdateException {

    public UpdateManifestException(String message) {
        super(message);
    }
}
