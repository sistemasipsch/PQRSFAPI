package co.clinicalhouse.pqrsf.service;

/** Formatos en que se descarga una solicitud, con lo que queda en la trazabilidad y en la auditoría. */
public enum FormatoDescarga {
    PDF("Se descargó el PDF de la solicitud."),
    EXCEL("Se descargó el Excel de la solicitud.");

    private final String descripcion;

    FormatoDescarga(String descripcion) { this.descripcion = descripcion; }

    public String descripcion() { return descripcion; }

    public String accion() { return "DESCARGA_" + name(); }

    public static FormatoDescarga de(String formato) {
        for (FormatoDescarga f : values()) if (f.name().equalsIgnoreCase(formato)) return f;
        throw new IllegalArgumentException("Formato de descarga no válido.");
    }
}
