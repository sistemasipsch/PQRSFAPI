package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

/**
 * Una fila por cada numeración. Cada módulo (PQRSF, reintegros, satisfacción) tiene una original, que siempre existe, y las que agregue
 * el Super Administrador. Pueden estar activas varias a la vez; la principal es la que usan la web y el correo. No guarda el último número: sirve para que dos radicaciones que
 * llegan en el mismo instante se atiendan una detrás de otra y nunca tomen el mismo consecutivo.
 * Guarda también lo que el Super Administrador cambió en Configuración → Consecutivos.
 */
@Entity
@Table(name = "series_consecutivo")
public class SerieConsecutivo {

    @Id
    @Column(length = 20)
    private String base;

    /** Letras con las que salen los números nuevos; null = las de siempre ({@link #base}). */
    @Column(length = 255)
    private String prefijo;

    /** Número desde el que se sigue contando en {@link #desdeAnio}. Los demás años arrancan en 1. */
    private Integer desde;

    @Column(name = "desde_anio")
    private Integer desdeAnio;

    /** Módulo al que pertenece (la {@link #base} de su numeración original); null = esta es la original. */
    @Column(length = 20)
    private String modulo;

    /** Se puede usar para radicar. null = activa si es la original, inactiva si es agregada. */
    private Boolean activo;

    /** La que usa el módulo cuando nadie elige (web y correo). Si ninguna lo es, la original. */
    private Boolean principal;

    protected SerieConsecutivo() {}

    /** Numeración agregada por el Super Administrador. */
    public SerieConsecutivo(String base, String modulo) {
        this.base = base;
        this.modulo = modulo;
        this.activo = false;
    }

    public SerieConsecutivo(String base) {
        this.base = base;
    }

    public String getBase() { return base; }

    public boolean esOriginal() { return modulo == null; }
    public String getModulo() { return modulo == null ? base : modulo; }

    public boolean isActivo() { return activo == null ? esOriginal() : activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public boolean isPrincipal() { return Boolean.TRUE.equals(principal); }
    public void setPrincipal(boolean principal) { this.principal = principal; }

    public String getPrefijo() { return prefijo == null ? base : prefijo; }

    /** Menor número que puede salir ese año. */
    public int minimo(int anio) { return desde != null && desdeAnio != null && desdeAnio == anio ? desde : 1; }

    public void configurar(String prefijo, int desde, int anio) {
        this.prefijo = prefijo;
        this.desde = desde;
        this.desdeAnio = anio;
    }
}
