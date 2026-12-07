package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.ActualizarPerfilDTO;
import co.clinicalhouse.pqrsf.dto.CrearUsuarioRequestDTO;
import co.clinicalhouse.pqrsf.dto.LoginRequestDTO;
import co.clinicalhouse.pqrsf.dto.LoginResponseDTO;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.security.AccesoUsuariosService;

import java.util.List;

public interface AuthService {
    LoginResponseDTO autenticar(LoginRequestDTO request, String ipOrigen, String userAgent);
    void inicializarUsuarioJefeSiNoExiste();
    String solicitarRecuperacion(String correo, String ipOrigen, String userAgent);
    void confirmarRecuperacion(String correo, String codigo, String nuevoPassword, String ipOrigen, String userAgent);
    /** Usuarios que la sesión administra (todos para el Super Admin; los de sus sedes para un coordinador). */
    List<Usuario> listarUsuarios(AccesoUsuariosService.Alcance alcance);

    /** Crea un usuario (Super Admin, o coordinador de sede dentro de sus sedes). */
    Usuario crearUsuario(CrearUsuarioRequestDTO request, AccesoUsuariosService.Alcance alcance, String ipOrigen);

    Usuario cambiarEstadoUsuario(Long id, boolean activo, AccesoUsuariosService.Alcance alcance, String ipOrigen);

    /** Elimina un usuario permanentemente. Reasigna cualquier PQRSF a su cargo a 'Sin asignar'. */
    void eliminarUsuario(Long id, String superAdmin, String usuarioSesion, String ipOrigen);

    /** Asigna una nueva contraseña a un usuario (desde el módulo de Usuarios). */
    Usuario cambiarPasswordUsuario(Long id, String nuevoPassword, AccesoUsuariosService.Alcance alcance, String ipOrigen);

    /** Actualiza nombre, correo, cargo y/o contraseña del usuario autenticado. Devuelve nueva sesión. */
    LoginResponseDTO actualizarPerfil(String correoActual, ActualizarPerfilDTO dto, String ipOrigen, String userAgent);

    /** Datos y permisos vigentes de la sesión (sin token nuevo). */
    LoginResponseDTO sesionActual(String correo);

    /**
     * Modifica los datos de un usuario (nombre, correo, cargo, área, sedes, rol y/o firma) desde el módulo de Usuarios.
     * sedes y firma: null = no se cambian.
     */
    Usuario editarUsuario(Long id, String nombre, String correo, String cargo, String area, java.util.List<String> sedes,
                          String rol, java.util.Map<String, ?> firma, AccesoUsuariosService.Alcance alcance, String ipOrigen);

    /** El usuario de la sesión configura la firma de sus respuestas por correo. Devuelve la sesión actualizada. */
    LoginResponseDTO actualizarFirma(String correoSesion, java.util.Map<String, ?> firma, String ipOrigen, String userAgent);
}
