package com.grupo05.negociar.service.seguridad.impl;

import com.grupo05.negociar.common.exception.ReglaNegocioException;
import com.grupo05.negociar.model.entidades.seguridad.Rol;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import com.grupo05.negociar.repository.seguridad.RolRepository;
import com.grupo05.negociar.repository.seguridad.UsuarioRepository;
import com.grupo05.negociar.service.seguridad.PasswordPolicy;
import com.grupo05.negociar.service.seguridad.UsuarioService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class UsuarioServiceImpl implements UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;

    private static final Pattern DNI_PATTERN = Pattern.compile("\\d{8}");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final String PBKDF2_PREFIX = "{pbkdf2}";
    private static final Pbkdf2PasswordEncoder LEGACY_PBKDF2_ENCODER =
            Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private static final BCryptPasswordEncoder LEGACY_BCRYPT_ENCODER = new BCryptPasswordEncoder();
    private static final int MAX_PASSWORD_LENGTH = 256;

    @Override
    public Usuario registrar(Usuario usuario, Long idRol) {
        Rol rol = rolRepository.findById(idRol)
                .orElseThrow(() -> new ReglaNegocioException("El rol seleccionado no existe"));
        if (!Boolean.TRUE.equals(rol.getEstado())) {
            throw new ReglaNegocioException("No se puede asignar un rol inactivo");
        }

        usuario.setRol(rol);
        prepararRegistro(usuario);
        usuario.setEstado(true);
        usuario.setFechaCreacion(OffsetDateTime.now());

        return usuarioRepository.save(usuario);
    }

    @Override
    public Usuario registrarCuenta(Usuario usuario) {
        Rol rol = rolRepository.findByNombre("USUARIO")
                .filter(r -> Boolean.TRUE.equals(r.getEstado()))
                .orElseThrow(() -> new ReglaNegocioException("El rol básico no está disponible"));

        usuario.setRol(rol);
        prepararRegistro(usuario);
        usuario.setEstado(true);
        usuario.setFechaCreacion(OffsetDateTime.now());
        return usuarioRepository.save(usuario);
    }

    @Override
    public Usuario modificar(Long id, Usuario usuario, Long idRol) {
        Usuario existente = obtenerPorId(id);

        String nombres = usuario.getNombres();
        String apellidos = usuario.getApellidos();
        if (nombres == null || nombres.isBlank() || nombres.trim().length() > 100
                || apellidos == null || apellidos.isBlank() || apellidos.trim().length() > 100) {
            throw new ReglaNegocioException("Nombres y apellidos son obligatorios y no deben exceder 100 caracteres");
        }

        if (usuario.getCorreo() != null) {
            String correo = usuario.getCorreo().trim().toLowerCase();
            validarCorreo(correo);
            if (!correo.equalsIgnoreCase(existente.getCorreo()) && usuarioRepository.existsByCorreo(correo)) {
                throw new ReglaNegocioException("El correo ya está en uso por otro usuario");
            }
            existente.setCorreo(correo);
        }

        if (usuario.getDni() != null) {
            String dni = usuario.getDni().trim();
            dni = dni.isEmpty() ? null : dni;
            if (dni != null && !DNI_PATTERN.matcher(dni).matches()) {
                throw new ReglaNegocioException("El DNI debe tener exactamente 8 dígitos");
            }
            if (dni != null && !dni.equals(existente.getDni()) && usuarioRepository.existsByDni(dni)) {
                throw new ReglaNegocioException("El DNI ya se encuentra registrado");
            }
            existente.setDni(dni);
        }

        if (idRol != null) {
            Rol rol = rolRepository.findById(idRol)
                    .orElseThrow(() -> new ReglaNegocioException("El rol seleccionado no existe"));
            if (!Boolean.TRUE.equals(rol.getEstado())) {
                throw new ReglaNegocioException("No se puede asignar un rol inactivo");
            }
            existente.setRol(rol);
        }

        existente.setNombres(nombres.trim());
        existente.setApellidos(apellidos.trim());

        if (usuario.getPasswordHash() != null && !usuario.getPasswordHash().trim().isEmpty()) {
            existente.setPasswordHash(hashearPassword(usuario.getPasswordHash()));
        }

        return usuarioRepository.save(existente);
    }

    @Override
    public void cambiarEstado(Long id, boolean estado) {
        Usuario usuario = obtenerPorId(id);
        usuario.setEstado(estado);
        usuarioRepository.save(usuario);
    }

    @Override
    public Usuario autenticar(String correo, String password) {
        if (correo == null || password == null || password.length() > MAX_PASSWORD_LENGTH) {
            throw new ReglaNegocioException("Usuario o contraseña incorrectos");
        }
        Usuario usuario = usuarioRepository.findByCorreo(correo.trim().toLowerCase())
                .orElseThrow(() -> new ReglaNegocioException("Usuario o contraseña incorrectos"));

        if (!Boolean.TRUE.equals(usuario.getEstado())
                || usuario.getRol() == null
                || !Boolean.TRUE.equals(usuario.getRol().getEstado())) {
            throw new ReglaNegocioException("Usuario o contraseña incorrectos");
        }

        String hashAlmacenado = usuario.getPasswordHash();
        boolean esBcrypt = esHashBcrypt(hashAlmacenado);
        if (esBcrypt && !passwordPolicy.fitsBcryptLimit(password)) {
            throw new ReglaNegocioException("Usuario o contraseña incorrectos");
        }
        if (!verificarPassword(password, hashAlmacenado)) {
            throw new ReglaNegocioException("Usuario o contraseña incorrectos");
        }

        if ((!esBcrypt && passwordPolicy.fitsBcryptLimit(password))
                || (esBcrypt && passwordEncoder.upgradeEncoding(hashAlmacenado))) {
            usuario.setPasswordHash(passwordEncoder.encode(password));
        }
        usuario.setUltimoAcceso(OffsetDateTime.now());
        Usuario guardado = usuarioRepository.save(usuario);
        return usuarioRepository.findByIdWithRol(guardado.getIdUsuario())
                .orElseThrow(() -> new ReglaNegocioException("Usuario no encontrado"));
    }

    @Override
    public Usuario obtenerPorId(Long id) {
        return usuarioRepository.findByIdWithRol(id)
                .orElseThrow(() -> new ReglaNegocioException("Usuario no encontrado con ID: " + id));
    }

    @Override
    public List<Usuario> listarTodos() {
        return usuarioRepository.findAll();
    }

    @Override
    public List<Usuario> listarActivos() {
        return usuarioRepository.findByEstadoTrue();
    }

    private void prepararRegistro(Usuario usuario) {
        if (usuario.getNombres() == null || usuario.getNombres().isBlank()
                || usuario.getApellidos() == null || usuario.getApellidos().isBlank()) {
            throw new ReglaNegocioException("Los nombres y apellidos son obligatorios");
        }
        if (usuario.getCorreo() == null || usuario.getCorreo().isBlank()) {
            throw new ReglaNegocioException("El correo electrónico es obligatorio");
        }
        usuario.setNombres(usuario.getNombres().trim());
        usuario.setApellidos(usuario.getApellidos().trim());
        if (usuario.getNombres().length() > 100 || usuario.getApellidos().length() > 100) {
            throw new ReglaNegocioException("Nombres y apellidos no deben exceder 100 caracteres");
        }

        String correo = usuario.getCorreo().trim().toLowerCase();
        validarCorreo(correo);
        usuario.setCorreo(correo);
        if (usuarioRepository.existsByCorreo(usuario.getCorreo())) {
            throw new ReglaNegocioException("El correo ya se encuentra registrado");
        }

        String dni = usuario.getDni();
        if (dni != null) {
            dni = dni.trim();
            if (dni.isEmpty()) {
                dni = null;
            } else if (!DNI_PATTERN.matcher(dni).matches()) {
                throw new ReglaNegocioException("El DNI debe tener exactamente 8 dígitos");
            } else if (usuarioRepository.existsByDni(dni)) {
                throw new ReglaNegocioException("El DNI ya se encuentra registrado");
            }
        }
        usuario.setDni(dni);
        usuario.setPasswordHash(hashearPassword(usuario.getPasswordHash()));
    }

    private void validarCorreo(String correo) {
        if (correo.isBlank() || correo.length() > 150 || !EMAIL_PATTERN.matcher(correo).matches()) {
            throw new ReglaNegocioException("Ingresa un correo válido de máximo 150 caracteres");
        }
    }

    private String hashearPassword(String password) {
        passwordPolicy.validate(password);
        return passwordEncoder.encode(password);
    }

    private boolean verificarPassword(String password, String almacenado) {
        if (esHashPbkdf2(almacenado)) {
            return LEGACY_PBKDF2_ENCODER.matches(password, almacenado.substring(PBKDF2_PREFIX.length()));
        }
        if (esHashBcrypt(almacenado)) {
            return LEGACY_BCRYPT_ENCODER.matches(password, almacenado);
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            String hashSha256 = HexFormat.of().formatHex(hash);
            return MessageDigest.isEqual(
                    hashSha256.getBytes(StandardCharsets.US_ASCII),
                    almacenado.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("No está disponible SHA-256 para validar credenciales", e);
        }
    }

    private boolean esHashBcrypt(String hash) {
        return hash != null && (hash.startsWith("$2a$") || hash.startsWith("$2b$") || hash.startsWith("$2y$"));
    }

    private boolean esHashPbkdf2(String hash) {
        return hash != null && hash.startsWith(PBKDF2_PREFIX);
    }
}
