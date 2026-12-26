package com.tryouraitools.einvoice;

import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.credentialStore.Credentials;
import com.intellij.ide.passwordSafe.PasswordSafe;

public final class EinvoiceKeyStore {

    private static final CredentialAttributes ATTR =
            new CredentialAttributes("com.tryouraitools.einvoice.ProApiKey", "pro_api_key");

    private EinvoiceKeyStore() {}

    public static void saveApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            PasswordSafe.getInstance().set(ATTR, null);
        } else {
            PasswordSafe.getInstance().set(ATTR, new Credentials("pro_api_key", apiKey.trim()));
        }
    }

    public static String loadApiKey() {
        return PasswordSafe.getInstance().getPassword(ATTR);
    }
}
