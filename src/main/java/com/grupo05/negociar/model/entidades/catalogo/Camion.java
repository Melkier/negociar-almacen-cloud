package com.grupo05.negociar.model.entidades.catalogo;

import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;

@Entity
@Table(name = "camiones", schema = "inventario")
@Getter
@Setter
@NoArgsConstructor
public class Camion implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_camion")
    private Long idCamion;

    @NotBlank
    @Size(max = 30)
    @Column(name = "codigo", length = 30, nullable = false, unique = true)
    private String codigo;

    @NotBlank
    @Size(max = 20)
    @Column(name = "placa", length = 20, nullable = false, unique = true)
    private String placa;

    @Size(max = 150)
    @Column(name = "descripcion", length = 150)
    private String descripcion;

    @NotNull
    @DecimalMin(value = "0.001")
    @Column(name = "capacidad_carga_kg", precision = 12, scale = 3, nullable = false)
    private BigDecimal capacidadCargaKg;

    @NotNull
    @Column(name = "estado", nullable = false)
    private Boolean estado = true;
}
