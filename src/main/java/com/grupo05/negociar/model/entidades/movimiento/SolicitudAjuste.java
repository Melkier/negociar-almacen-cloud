package com.grupo05.negociar.model.entidades.movimiento;

import com.grupo05.negociar.model.entidades.inventario.Existencia;
import com.grupo05.negociar.model.entidades.seguridad.Usuario;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;

@Entity
@Table(name = "solicitudes_ajuste", schema = "inventario")
@Getter
@Setter
public class SolicitudAjuste {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false) @JoinColumn(name = "id_existencia", nullable = false)
    private Existencia existencia;
    @ManyToOne(optional = false) @JoinColumn(name = "id_solicitante", nullable = false)
    private Usuario solicitante;
    @Column(nullable = false) private Long saldoBase;
    @Column(nullable = false) private Long reservadoBase;
    @Column(nullable = false) private Long cantidadConteo;
    @Column(nullable = false, length = 250) private String motivo;
    @Column(columnDefinition = "text") private String observacion;
    @Column(nullable = false, length = 20) private String estado = "PENDIENTE";
    @Column(nullable = false) private OffsetDateTime fechaSolicitud = OffsetDateTime.now();
    @OneToOne @JoinColumn(name = "id_ajuste") private AjusteTecnico ajuste;
}
