package co.clinicalhouse.pqrsf.dto;

public class LoginResponseDTO {
    private String token;
    private String tipo = "Bearer";
    private Long id;
    private String nombre;
    private String correo;
    private String rol;
    private String cargo;
    private String area;
    private java.util.List<String> permisos = new java.util.ArrayList<>();
    /** Sedes asignadas al usuario (si su cargo tiene VER_TODAS_SEDES, ve además todas las demás). */
    private java.util.List<String> sedes = new java.util.ArrayList<>();
    /** Firma de correo tal como la configuró el usuario ("" = predeterminado). */
    private java.util.Map<String, String> firma = new java.util.LinkedHashMap<>();
    /** Firma con que salen sus respuestas (lo configurado + valores predeterminados). */
    private java.util.Map<String, String> firmaEfectiva = new java.util.LinkedHashMap<>();

    public LoginResponseDTO() {}

    public LoginResponseDTO(String token, Long id, String nombre, String correo, String rol, String cargo) {
        this.token = token;
        this.tipo = "Bearer";
        this.id = id;
        this.nombre = nombre;
        this.correo = correo;
        this.rol = rol;
        this.cargo = cargo;
    }

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }

    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }

    public java.util.List<String> getSedes() { return sedes; }
    public void setSedes(java.util.List<String> sedes) { this.sedes = sedes; }

    public java.util.Map<String, String> getFirma() { return firma; }
    public void setFirma(java.util.Map<String, String> firma) { this.firma = firma; }

    public java.util.Map<String, String> getFirmaEfectiva() { return firmaEfectiva; }
    public void setFirmaEfectiva(java.util.Map<String, String> firmaEfectiva) { this.firmaEfectiva = firmaEfectiva; }

    public java.util.List<String> getPermisos() { return permisos; }
    public void setPermisos(java.util.List<String> permisos) { this.permisos = permisos; }
}
