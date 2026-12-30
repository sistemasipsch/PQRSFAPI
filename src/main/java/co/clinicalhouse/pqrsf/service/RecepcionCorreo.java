package co.clinicalhouse.pqrsf.service;

import java.util.List;

/**
 * De dónde salió una solicitud que llegó por correo.
 *
 * @param remitente   correo de quien escribió
 * @param recibidoEl  fecha del correo: desde ahí corre el plazo
 * @param aceptadaPor funcionario que la aceptó en la sala de espera (o el sistema, si se radicó sola)
 * @param automatica  venía completa y se radicó sin esperar a que alguien la aceptara
 * @param faltantes   datos obligatorios del formulario que no venían y quedaron como «No informado»
 * @param notas       aclaraciones para la trazabilidad (p. ej. adjuntos que no se pudieron guardar)
 * @param enteControl el ente de control que la envió, o null
 */
public record RecepcionCorreo(String remitente, java.time.LocalDateTime recibidoEl, String aceptadaPor, boolean automatica, List<String> faltantes, List<String> notas,
                              String enteControl) {}
