package co.clinicalhouse.pqrsf.mail;

import co.clinicalhouse.pqrsf.model.Usuario;

/**
 * Firma que cierra un correo. Los correos automáticos usan la institucional; la respuesta
 * oficial al ciudadano usa la del funcionario que responde (Mi perfil → Firma de correo).
 */
public record Firma(String nombre, String cargo, String direccion, String telefono) {

    public static final String LEMA = "\"Una experiencia de atención\"";

    public static final Firma INSTITUCIONAL = new Firma(
            "Andrea Silva",
            "Coordinadora de servicio de la información y Atención al Usuario (SIAU) IPS CLINICAL HOUSE",
            "Dirección: Av. 1E # 11-152 Quinta Vélez",
            "Tel PBX: 3168343174");

    /**
     * Firma efectiva de un funcionario: lo que configuró y, en lo que dejó vacío,
     * su nombre y cargo de la cuenta y la dirección y el teléfono institucionales.
     */
    public static Firma de(Usuario u) {
        if (u == null) return INSTITUCIONAL;
        return new Firma(
                o(u.getFirmaNombre(), o(u.getNombre(), INSTITUCIONAL.nombre())),
                o(u.getFirmaCargo(), o(u.getCargo(), "IPS CLINICAL HOUSE")),
                o(u.getFirmaDireccion(), INSTITUCIONAL.direccion()),
                o(u.getFirmaTelefono(), INSTITUCIONAL.telefono()));
    }

    private static String o(String valor, String predeterminado) {
        return valor == null || valor.isBlank() ? predeterminado : valor.trim();
    }
}
