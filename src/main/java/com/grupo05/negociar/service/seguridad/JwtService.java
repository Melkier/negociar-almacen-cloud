package com.grupo05.negociar.service.seguridad;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Service
public class JwtService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int MAX_TOKEN_LENGTH = 8192;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final byte[] secret;
    private final long expirationSeconds;

    public JwtService(
            ObjectMapper objectMapper,
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-seconds}") long expirationSeconds) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("JWT_SECRET debe tener al menos 32 bytes");
        }
        if (expirationSeconds <= 0) {
            throw new IllegalArgumentException("La expiración JWT debe ser positiva");
        }
        this.objectMapper = objectMapper;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationSeconds = expirationSeconds;
    }

    public String crearToken(Usuario usuario) {
        long ahora = Instant.now().getEpochSecond();
        Map<String, Object> encabezado = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> contenido = Map.of(
                "sub", usuario.getCorreo(),
                "uid", usuario.getIdUsuario(),
                "rol", usuario.getRol().getNombre(),
                "iat", ahora,
                "exp", ahora + expirationSeconds);
        try {
            String header = ENCODER.encodeToString(objectMapper.writeValueAsBytes(encabezado));
            String payload = ENCODER.encodeToString(objectMapper.writeValueAsBytes(contenido));
            String mensaje = header + "." + payload;
            return mensaje + "." + ENCODER.encodeToString(firmar(mensaje));
        } catch (JacksonException | GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo generar el token JWT", e);
        }
    }

    public Claims validarToken(String token) {
        if (token == null || token.length() > MAX_TOKEN_LENGTH) {
            throw tokenInvalido();
        }
        try {
            String[] partes = token.split("\\.", -1);
            if (partes.length != 3) {
                throw tokenInvalido();
            }

            String mensaje = partes[0] + "." + partes[1];
            byte[] firmaRecibida = DECODER.decode(partes[2]);
            if (!MessageDigest.isEqual(firmar(mensaje), firmaRecibida)) {
                throw tokenInvalido();
            }

            Map<String, Object> encabezado = objectMapper.readValue(
                    DECODER.decode(partes[0]), new TypeReference<>() {});
            if (!"HS256".equals(encabezado.get("alg")) || !"JWT".equals(encabezado.get("typ"))) {
                throw tokenInvalido();
            }
            Map<String, Object> contenido = objectMapper.readValue(
                    DECODER.decode(partes[1]), new TypeReference<>() {});
            Object subject = contenido.get("sub");
            Object userId = contenido.get("uid");
            Object iat = contenido.get("iat");
            Object exp = contenido.get("exp");
            long ahora = Instant.now().getEpochSecond();
            if (!(subject instanceof String correo)
                    || correo.isBlank()
                    || !(userId instanceof Number id)
                    || !(iat instanceof Number emitido)
                    || !(exp instanceof Number expiracion)
                    || id.longValue() <= 0
                    || emitido.longValue() > ahora
                    || expiracion.longValue() <= ahora
                    || expiracion.longValue() <= emitido.longValue()) {
                throw tokenInvalido();
            }
            return new Claims(correo, id.longValue());
        } catch (ReglaNegocioException e) {
            throw e;
        } catch (JacksonException | IllegalArgumentException | GeneralSecurityException e) {
            throw tokenInvalido();
        }
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }

    private byte[] firmar(String mensaje) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
        return mac.doFinal(mensaje.getBytes(StandardCharsets.US_ASCII));
    }

    private ReglaNegocioException tokenInvalido() {
        return new ReglaNegocioException("El token es inválido o ha expirado");
    }

    public record Claims(String correo, long userId) {}
}
