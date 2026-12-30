package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Área / servicio de la IPS (Urgencias, Hospitalización, Facturación…). Gestionada solo por el Super Admin.
 * Pertenece a una o varias sedes: una solicitud solo se asigna a un área de su sede.
 */
@Entity
@Table(name = "areas")
public class Area {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String nombre;

    @Column(length = 255)
    private String descripcion;

    @Column(nullable = false)
    private Boolean activo = true;

    @Column(name = "creado_el", nullable = false, updatable = false)
    private LocalDateTime creadoEl = LocalDateTime.now();

    /** Sedes (por nombre, igual que en usuarios y solicitudes) en las que existe el área. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "area_sedes", joinColumns = @JoinColumn(name = "area_id"))
    @Column(name = "sede", nullable = false, length = 120)
    @OrderColumn(name = "orden")
    private List<String> sedes = new ArrayList<>();

    /** Jefes del área (id de usuario): reciben el aviso cuando una PQRSF del área se vence sin solución. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "area_jefes", joinColumns = @JoinColumn(name = "area_id"))
    @Column(name = "usuario_id", nullable = false)
    private Set<Long> jefes = new LinkedHashSet<>();

    public Area() {}

    public Area(String nombre, String descripcion) {
        this.nombre = nombre;
        this.descripcion = descripcion;
    }

    public List<String> getSedes() { return sedes; }
    public void setSedes(List<String> sedes) {
        List<String> nuevas = sedes == null ? List.of() : List.copyOf(sedes);
        this.sedes.clear();
        this.sedes.addAll(nuevas);
    }

    public Set<Long> getJefes() { return jefes; }
    public void setJefes(Collection<Long> jefes) {
        List<Long> nuevos = jefes == null ? List.of() : List.copyOf(jefes);
        this.jefes.clear();
        this.jefes.addAll(nuevos);
    }

    /** ¿El área existe en la sede? */
    public boolean estaEn(String sede) {
        return sede != null && sedes.stream().anyMatch(sede.trim()::equalsIgnoreCase);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }

    public LocalDateTime getCreadoEl() { return creadoEl; }
    public void setCreadoEl(LocalDateTime creadoEl) { this.creadoEl = creadoEl; }
}
