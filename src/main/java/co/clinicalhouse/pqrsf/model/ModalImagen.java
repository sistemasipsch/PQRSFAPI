package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * Imagen de un modal, guardada en base64 sin recomprimir (se conserva la calidad original).
 * La llave foránea tiene ON DELETE CASCADE: al eliminar el modal se elimina también su imagen.
 */
@Entity
@Table(name = "modal_imagenes")
public class ModalImagen {

    @Id
    @Column(name = "modal_id")
    private Long modalId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "modal_id", foreignKey = @ForeignKey(name = "fk_modal_imagen_modal"))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ModalFormulario modal;

    @Column(name = "contenido_base64", nullable = false, columnDefinition = "TEXT")
    private String contenidoBase64;

    public ModalImagen() {}

    public ModalImagen(ModalFormulario modal, String contenidoBase64) {
        this.modal = modal;
        this.contenidoBase64 = contenidoBase64;
    }

    public Long getModalId() { return modalId; }
    public ModalFormulario getModal() { return modal; }
    public String getContenidoBase64() { return contenidoBase64; }
    public void setContenidoBase64(String contenidoBase64) { this.contenidoBase64 = contenidoBase64; }
}
