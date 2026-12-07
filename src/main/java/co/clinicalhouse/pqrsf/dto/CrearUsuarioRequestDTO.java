package co.clinicalhouse.pqrsf.dto;

/** Datos de la nueva cuenta (la crea un Super Administrador o un coordinador de sede, en sus sedes). */
public class CrearUsuarioRequestDTO {

    private String nombre;
    private String correo;
    private String cargo;
    private String rol;
    private String password;
    private String area;
    /** Sedes del usuario (una o varias). */
    private java.util.List<String> sedes;
    /** Firma de correo (opcional): nombre, cargo, direccion, telefono. */
    private java.util.Map<String, String> firma;

    public java.util.Map<String, String> getFirma() { return firma; }
    public void setFirma(java.util.Map<String, String> firma) { this.firma = firma; }

    public java.util.List<String> getSedes() { return sedes; }
    public void setSedes(java.util.List<String> sedes) { this.sedes = sedes; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }


    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }

    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

}
