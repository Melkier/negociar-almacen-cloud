package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

@Component
public class PasswordPolicy {

    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_LENGTH = 256;
    private static final int MAX_BCRYPT_BYTES = 72;
    private static final Pattern LOWERCASE = Pattern.compile("[a-záéíóúñ]");
    private static final Pattern UPPERCASE = Pattern.compile("[A-ZÁÉÍÓÚÑ]");
    private static final Pattern DIGIT = Pattern.compile("\\d");
    private static final Pattern SPECIAL = Pattern.compile("[^A-Za-z0-9]");

    public void validate(String password) {
        if (password == null
                || password.length() < MIN_PASSWORD_LENGTH
                || password.length() > MAX_PASSWORD_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_BYTES
                || !LOWERCASE.matcher(password).find()
                || !UPPERCASE.matcher(password).find()
                || !DIGIT.matcher(password).find()
                || !SPECIAL.matcher(password).find()) {
            throw new ReglaNegocioException(
                    "La contraseña debe tener entre 12 y 256 caracteres, ocupar hasta 72 bytes e incluir mayúscula, minúscula, número y símbolo");
        }
    }

    public boolean fitsBcryptLimit(String password) {
        return password != null
                && password.getBytes(StandardCharsets.UTF_8).length <= MAX_BCRYPT_BYTES;
    }
}
