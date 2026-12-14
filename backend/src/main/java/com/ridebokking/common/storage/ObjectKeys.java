package com.ridebokking.common.storage;

/** Only server-made keys: folder/name with letters, digits, dash, underscore and one extension. */
final class ObjectKeys {
    private ObjectKeys() {}

    static void check(String key) {
        if (key == null || !key.matches("[a-z0-9\\-]{1,40}/[A-Za-z0-9_\\-]{1,80}\\.[a-z0-9]{1,5}")) {
            throw new IllegalArgumentException("Bad storage key");
        }
    }
}
