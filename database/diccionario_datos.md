# Diccionario de Datos - Sistema PQRSF SIAU (IPS Clinical House)

## Visión General
Este modelo de datos soporta el ciclo de vida completo de las Peticiones, Quejas, Reclamos, Sugerencias y Felicitaciones (PQRSF) gestionadas por el Servicio de Información y Atención al Usuario (SIAU) de **IPS Clinical House** (`clinicalhouse.co`), garantizando trazabilidad rigurosa, auditoría inmutable y cumplimiento de la Ley 1581 de 2012 de Habeas Data en Salud.

---

## 1. Tabla: `usuarios`
Almacena las cuentas administrativas y operativas de SIAU autorizadas para acceder al portal de gestión.

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `id` | SERIAL | NO | Clave primaria autoincremental |
| `nombre` | VARCHAR(120) | NO | Nombre completo del funcionario (ej. "Jefe SIAU Clinical House") |
| `correo` | VARCHAR(150) | NO | Correo corporativo único (ej. `siau@clinicalhouse.co`) |
| `password_hash` | VARCHAR(255) | NO | Contraseña cifrada con algoritmo BCrypt |
| `rol` | VARCHAR(40) | NO | Rol en el sistema: `JEFE_SIAU`, `AUDITOR`, `ADMIN` |
| `cargo` | VARCHAR(100) | SÍ | Cargo institucional ("Jefe de SIAU") |
| `activo` | BOOLEAN | NO | Estado de la cuenta (TRUE = Activo, FALSE = Inactivo) |
| `ultimo_acceso` | TIMESTAMP | SÍ | Fecha y hora del último login exitoso |
| `creado_el` | TIMESTAMP | NO | Fecha de creación del registro |
| `actualizado_el` | TIMESTAMP | NO | Fecha de última modificación |

---

## 2. Tabla: `pqrsf`
Entidad principal que almacena el formulario radicado por el usuario/paciente.

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `id` | BIGSERIAL | NO | Clave primaria |
| `consecutivo` | VARCHAR(30) | NO | Identificador único formateado. **Inicia en `pqrs-ch-0001`** |
| `fecha_recepcion` | DATE | NO | Fecha en que se recibe o presenta la solicitud |
| `fecha_radicacion` | TIMESTAMP | NO | Marca de tiempo del registro en el sistema |
| **Datos Acompañante** | | | |
| `fam_primer_apellido` | VARCHAR(80) | NO | Primer apellido del familiar o acompañante |
| `fam_segundo_apellido` | VARCHAR(80) | NO | Segundo apellido del familiar o acompañante (opcional: vacío si no tiene) |
| `fam_primer_nombre` | VARCHAR(80) | NO | Primer nombre del familiar o acompañante |
| `fam_segundo_nombre` | VARCHAR(80) | SÍ | Segundo nombre del familiar o acompañante |
| `fam_tipo_documento` | VARCHAR(50) | NO | CC, TI, CE, Pasaporte, Registro Civil |
| `fam_numero_documento` | VARCHAR(30) | NO | Número de identificación |
| `fam_email` | VARCHAR(150) | NO | Correo del familiar; vacío desde que se usa el formato PSIAU-FO-05, que no lo pide |
| `fam_direccion` | VARCHAR(200) | NO | Dirección domiciliaria del familiar |
| `fam_telefono` | VARCHAR(30) | NO | Teléfono de contacto |
| **Datos Paciente** | | | |
| `pac_primer_apellido` | VARCHAR(80) | NO | Primer apellido del paciente |
| `pac_segundo_apellido` | VARCHAR(80) | NO | Segundo apellido del paciente (opcional: vacío si no tiene) |
| `pac_primer_nombre` | VARCHAR(80) | NO | Primer nombre del paciente |
| `pac_segundo_nombre` | VARCHAR(80) | SÍ | Segundo nombre del paciente |
| `pac_tipo_documento` | VARCHAR(50) | NO | Los 13 tipos del formato PSIAU-FO-05 |
| `pac_numero_documento` | VARCHAR(30) | NO | Número de documento del paciente (vacío con «Adulto/Menor sin identificación») |
| `pac_email` | VARCHAR(150) | NO | Correo electrónico del paciente |
| `pac_direccion` | VARCHAR(200) | NO | Dirección del paciente |
| `pac_telefono` | VARCHAR(30) | NO | Teléfono del paciente |
| `pac_regimen` | VARCHAR(50) | NO | Contributivo, Subsidiado, Especial, Particular |
| `pac_entidad` | VARCHAR(120) | NO | EPS / Aseguradora de salud |
| `pac_poblacion` | VARCHAR(50) | NO | Los 16 tipos del formato PSIAU-FO-05; los registros anteriores conservan la lista vieja |
| **Detalle Solicitud** | | | |
| `tipo_solicitud` | VARCHAR(30) | NO | `(P) Petición`, `(Q) Queja`, `(R) Reclamo`, `(S) Sugerencia`, `(F) Felicitación` |
| `descripcion` | TEXT | NO | Narración detallada de los hechos |
| `observaciones` | TEXT | SÍ | Observaciones del formato (opcional) |
| `firma` | TEXT | SÍ | Firma dibujada: PNG como data URL (opcional) |
| `firma_documento` | VARCHAR(30) | SÍ | C.C. de quien firma (opcional) |
| **Respuesta (A/B/C)** | | | |
| `medio_respuesta` | VARCHAR(2) | NO | Canal elegido: `A` (Domicilio), `B` (Personal/Teléfono), `C` (Correo) |
| `resp_direccion` | VARCHAR(200) | SÍ | Requerido si `medio_respuesta = 'A'` |
| `resp_barrio` | VARCHAR(100) | SÍ | Requerido si `medio_respuesta = 'A'` |
| `resp_municipio` | VARCHAR(100) | SÍ | Requerido si `medio_respuesta = 'A'` |
| `resp_celular` | VARCHAR(30) | SÍ | Requerido si `medio_respuesta = 'B'` |
| `resp_telefono_fijo` | VARCHAR(30) | SÍ | Opcional si `medio_respuesta = 'B'` |
| `resp_correo` | VARCHAR(150) | SÍ | Requerido si `medio_respuesta = 'C'` |
| **Control** | | | |
| `estado` | VARCHAR(30) | NO | `radicado`, `revisado`, `en proceso`, `solucionado` |
| `fecha_actualizacion` | TIMESTAMP | NO | Actualizado por trigger en cada cambio |
| **Origen y autoría** | | | |
| `origen` | VARCHAR(20) | SÍ | `WEB` (formulario público) o `MANUAL` (radicada por un funcionario en el panel). NULL en registros antiguos = `WEB` |
| `radicado_por` | VARCHAR(150) | SÍ | Correo del funcionario que radicó (solo `MANUAL`) |
| `radicado_por_nombre` | VARCHAR(120) | SÍ | Nombre del funcionario al momento de radicar |
| `area_asignada_por` | VARCHAR(150) | SÍ | Correo de quien asignó el área actual |
| `area_asignada_por_nombre` | VARCHAR(120) | SÍ | Nombre de quien asignó el área actual |
| `fecha_asignacion_area` | TIMESTAMP | SÍ | Fecha y hora de la asignación del área actual |

---

## 3. Tabla: `pqrsf_adjuntos`
Archivos adjuntos cargados como soporte (hasta 3 archivos, máx 2MB por archivo, formatos Word, PDF, JPG).

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `id` | BIGSERIAL | NO | Clave primaria |
| `pqrsf_id` | BIGINT | NO | FK a `pqrsf.id` (ON DELETE CASCADE) |
| `nombre_original` | VARCHAR(255) | NO | Nombre con el que el usuario cargó el archivo |
| `nombre_almacenado` | VARCHAR(255) | NO | Nombre único generado en el servidor con UUID/timestamp |
| `ruta_almacenamiento` | VARCHAR(500) | NO | Ruta en el sistema de archivos del servidor |
| `tipo_mime` | VARCHAR(120) | NO | MIME type (`application/pdf`, `image/jpeg`, etc.) |
| `tamano_bytes` | BIGINT | NO | Peso del archivo en bytes |
| `subido_el` | TIMESTAMP | NO | Fecha y hora de carga |

---

## 4. Tabla: `traza_pqrsf`
Historial de estados y cambios de gestión de la solicitud (Tracking del SIAU).

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `id` | BIGSERIAL | NO | Clave primaria |
| `pqrsf_id` | BIGINT | NO | FK a `pqrsf.id` |
| `estado_anterior` | VARCHAR(30) | SÍ | Estado previo (`NULL` al momento de radicación) |
| `estado_nuevo` | VARCHAR(30) | NO | Nuevo estado asignado (`radicado`, `revisado`, `en proceso`, `solucionado`) |
| `observacion` | TEXT | SÍ | Justificación, notas internas o comentarios de la Jefe SIAU |
| `usuario_responsable` | VARCHAR(150) | NO | Usuario que ejecutó la acción (`siau@clinicalhouse.co` o `SISTEMA_WEB`) |
| `fecha_registro` | TIMESTAMP | NO | Marca de tiempo exacta del cambio |

---

## 5. Tabla: `auditoria_pqrsf`
Bitácora inmutable de auditoría para seguridad, control interno y cumplimiento normativo.

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `id` | BIGSERIAL | NO | Clave primaria |
| `entidad` | VARCHAR(50) | NO | Entidad afectada (`PQRSF`, `USUARIO`, `ADJUNTO`, `SISTEMA`) |
| `entidad_id` | VARCHAR(50) | SÍ | Consecutivo o ID del registro |
| `accion` | VARCHAR(50) | NO | `RADICACION`, `RADICACION_MANUAL`, `LOGIN_EXITOSO`, `LOGIN_FALLIDO`, `CAMBIO_ESTADO`, `CONSULTA_DETALLE` |
| `usuario` | VARCHAR(150) | NO | Correo o identificador de quien realiza la acción |
| `ip_origen` | VARCHAR(45) | SÍ | Dirección IP del cliente |
| `navegador_agente` | VARCHAR(255) | SÍ | User-Agent del navegador |
| `detalles` | JSONB | SÍ | Objeto JSON con snapshot estructurado del evento |
| `fecha_evento` | TIMESTAMP | NO | Momento exacto del registro |

---

## 6. Tabla: `area_sedes`
Sedes a las que pertenece cada área (una o varias). Una solicitud solo se asigna a un área de su sede.

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `area_id` | BIGINT | NO | FK a `areas.id` |
| `sede` | VARCHAR(120) | NO | Nombre de la sede |
| `orden` | INTEGER | NO | Posición en la lista (clave primaria junto con `area_id`) |

---

## 7. Tabla: `area_jefes`
Jefes de cada área: reciben un correo si a una PQRSF del área le faltan 7 horas y sigue sin solución.

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `area_id` | BIGINT | NO | FK a `areas.id` |
| `usuario_id` | BIGINT | NO | Usuario jefe del área |

---

## 8. Tabla: `alertas_sla`
Avisos del semáforo ya enviados por correo. Sirve para no repetirlos. Columna `aviso` (INTEGER, admite nulo): 1 = faltan 10 horas (encargado), 2 = faltan 7 horas (encargado y jefe).

| Campo | Tipo | Nulo | Descripción |
|---|---|---|---|
| `id` | BIGSERIAL | NO | Clave primaria |
| `pqrsf_id` | BIGINT | NO | Solicitud |
| `tipo` | VARCHAR(20) | NO | `POR_VENCER` o `VENCIDA` |
| `destinatario` | VARCHAR(150) | NO | Correo al que se envió |
| `estado` | VARCHAR(30) | NO | Estado de la solicitud al enviar el aviso |
| `enviada_el` | TIMESTAMP | NO | Fecha y hora del envío |

## Radicación manual de reintegros y encuestas

Las tablas `reintegros` y `encuestas_satisfaccion` tienen las mismas columnas de origen que `pqrsf`:

| Columna | Tipo | Nulo | Descripción |
|---|---|---|---|
| `origen` | VARCHAR(20) | SÍ | `WEB` o `MANUAL`; NULL en registros anteriores (= `WEB`) |
| `radicado_por` | VARCHAR(150) | SÍ | Correo del funcionario que la registró (solo `MANUAL`) |
| `radicado_por_nombre` | VARCHAR(120) | SÍ | Nombre del funcionario al momento de registrarla |

## Plazos en horas laborales o corridas
Cada PQRSF guarda al radicarse las reglas de su plazo; cambiar la configuración no altera las que ya existen.

| Campo de `pqrsf` | Tipo | Nulo | Descripción |
|---|---|---|---|
| `sla_plazo_horas` | BIGINT | SÍ | Plazo en horas. Nulo en solicitudes anteriores a esta función, hasta el primer cambio de configuración |
| `sla_umbral` | DOUBLE PRECISION | SÍ | Parte del plazo (0-1) desde la que está «por vencer» |
| `sla_jornada` | VARCHAR(40) | SÍ | Horario laboral: `12345\|08:00\|12:00\|14:00\|18:00` (1 = lunes; mañana y tarde). Nulo = horas corridas |

En `config_sla`: `<NIVEL>_LABORAL` (1 = horas laborales), `JORNADA_DIAS`, `JORNADA_INICIO` y `JORNADA_FIN` (mañana), `JORNADA_INICIO_2` y `JORNADA_FIN_2` (tarde), en minutos desde las 00:00.

## Radicación por correo

En `pqrsf`, `origen = 'CORREO'` indica que la solicitud llegó al buzón de la jefe SIAU y se radicó sola. Los datos obligatorios
que no venían quedan como `No informado`, y `acepta_tratamiento_datos` queda nulo.

- `pqrsf.inicio_plazo` TIMESTAMP (v18): fecha del correo, desde la que corre el plazo (la sala de espera también cuenta). NULL = desde `fecha_radicacion`.
- `correos_revisados`: correos ya revisados (`mensaje_id` único) y su resultado: `RADICADO`, `SIN_COINCIDENCIA`, `OMITIDO` o `ERROR` (debe radicarse a mano).
- `solicitudes_correo`: sala de espera de las PQRSF que llegan por correo (`PENDIENTE`, `ACEPTADA`, `RECHAZADA`), con los datos leídos del mensaje y sus adjuntos, quién la resolvió y el `consecutivo` si se aceptó. Los archivos están en `solicitudes_correo_adjuntos`; al aceptarla pasan a `pqrsf_adjuntos`. `corregidos` (v15): campos que corrigió un funcionario (JSON); volver a leer el correo no los cambia.
- `buzones_correo`: hasta qué correo va la revisión de cada buzón.

## Consecutivos y archivos de respuesta (v14)

- `encuestas_satisfaccion.consecutivo` VARCHAR(30), único: `CH-SAT-AAAA-00001`. Las cuatro numeraciones (`PQRSF-CH`, `CH-REI`, `CH-SAT` y `CH`, esta de 4 cifras) empiezan desde uno cada 1 de enero, hora de Colombia.
- `solicitudes_correo.correo_cancelacion` TEXT: asunto y mensaje que se le enviaron a la persona al cancelar; NULL si no se le escribió.
- `salidas` (v23): todo lo que lleva consecutivo `CH-AAAA-0001`. `tipo` = `INTERNA` (solicitud a otra entidad), `PQRSF` o `REINTEGRO` (respuesta que solucionó la solicitud `radicado`). Comparten la cuenta, en el orden en que salen. Los archivos de las internas están en `salida_adjuntos`.
- `pqrsf.consecutivo_respuesta` y `reintegros.consecutivo_respuesta` (v23): el consecutivo de `salidas` con el que se solucionó; null si sigue abierta o se cerró antes de v23.
- `series_consecutivo`: una fila por numeración (`base`). Se bloquea mientras se radica para que dos solicitudes simultáneas no tomen el mismo número. `prefijo` (NULL = `base`), `desde` y `desde_anio`: lo que se cambió en Configuración → Consecutivos. `modulo` y `activo` (v19): numeraciones agregadas a un módulo (`base` = `PQRSF-CH_2`…); puede haber varias activas. `principal` (v21): la que usan la web y el correo; si ninguna lo es, la original.
- `traza_pqrsf` y `reintegro_trazas`, columnas `correo_destino`, `asunto` y `mensaje` (v24): la respuesta completa que se envió; NULL en los demás movimientos y en las respuestas anteriores. Es lo que muestra la pestaña «Solución».
- `reintegro_adjuntos.tipo_documento` = `RESPUESTA` (v24): archivo que envió el funcionario al solucionar.
- `pqrsf_adjuntos.en_respuesta` BOOLEAN: `true` si el archivo lo envió un funcionario en la respuesta; NULL si lo aportó el ciudadano.

## Tutelas y entes de control (v25)

- `tutelas`: tutelas, desacatos, fallos y requerimientos. Nace `en espera` (sin `consecutivo`) o ya `radicado`; en la sala de espera puede quedar `cancelada`. Después usa los mismos estados de una PQRSF. `consecutivo` = `TUT-CH-00001-27`, el año al final con dos cifras.
- `tutelas.radicado_externo`: los 23 dígitos del proceso o el número del oficio. `fecha_recepcion`: cuándo se notificó; desde ahí corre el término, también en espera. `plazo` y `unidad` (`HORAS` corridas o `DIAS_HABILES`) son el término; con `limite_exacto` la fecha límite se escribió a mano.
- `tutelas.mensaje_id`: identificador del correo, para no recibirlo dos veces. `motivo`: por qué se clasificó así. `aviso_enviado`: último aviso de vencimiento (1 por vencer, 2 urgente, 3 vencida).
- `tipos_tutela`: el catálogo de Configuración → Tipos de tutela. `clase` = `TUTELA` (la envía un juzgado) o `ENTE_CONTROL`. `palabras`: con qué se reconoce en los correos; si coinciden varios tipos gana el de menor `orden`. `plazo` se usa cuando el documento no dice otro.
- `tutela_adjuntos.tipo_documento`: `RECIBIDO` o `RESPUESTA`. `tutela_trazas`: igual que `reintegro_trazas`.
- `salidas.tipo` acepta también `TUTELA`: la respuesta que solucionó una tutela o un requerimiento.

## Encuesta de satisfacción de servicios (v26)

- `encuestas_servicios`: respuestas del formulario de Google que se abre con el QR de las tarjetas. Es otra encuesta, distinta de `encuestas_satisfaccion`. Se cargan subiendo el Excel; `clave` es la huella de cada respuesta para que no entre dos veces.
- `encuestas_servicios.atencion`, `oportunidad`, `canales`, `experiencia`, `recomendaria`: lo contestado, en minúsculas. `profesional` y `responsable` están como los escribieron; `profesional_grupo` y `responsable_grupo`, en mayúsculas y sin tildes ni signos, son los que cuentan en los reportes.
- `tarjeta_qr`: una sola fila (`id` = 1) con lo de Configuración → Tarjeta QR. `imagen` NULL = diseño del sistema; `poner_qr` = `false` si la imagen ya trae su código. `qr_x`, `qr_y` y `qr_lado` en porcentaje.

## Entes de control (v27)

- `pqrsf.ente_control` y `solicitudes_correo.ente_control`: el ente (Supersalud, Personería…) que envió la solicitud, por correo o en papel; NULL si la presentó una persona. Es una PQRSF normal: solo cambia cómo llegó.
- `tutelas` queda para lo de los juzgados. Los requerimientos de entes anteriores a v27 siguen ahí. Los tipos con `clase` = `ENTE_CONTROL` de `tipos_tutela` se usan para reconocer sus correos.
