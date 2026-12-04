package com.grupo05.negociar.repository.seguridad;

import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"rol"})
    Optional<Usuario> findByCorreo(String correo);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"rol"})
    @Query("SELECT u FROM Usuario u WHERE u.idUsuario = :idUsuario")
    Optional<Usuario> findByIdWithRol(@Param("idUsuario") Long idUsuario);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.idUsuario = :idUsuario")
    Optional<Usuario> findByIdWithLock(@Param("idUsuario") Long idUsuario);

    boolean existsByCorreo(String correo);

    boolean existsByDni(String dni);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"rol"})
    List<Usuario> findAll();

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"rol"})
    List<Usuario> findByEstadoTrue();
}
