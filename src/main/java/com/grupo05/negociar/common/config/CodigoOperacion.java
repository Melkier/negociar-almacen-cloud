package com.grupo05.negociar.common.config;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.UUID;

public final class CodigoOperacion {
    private CodigoOperacion() {
    }

    public static String nuevo(String prefijo) {
        UUID uuid = UUID.randomUUID();
        byte[] bytes = ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits()).array();
        return prefijo + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
