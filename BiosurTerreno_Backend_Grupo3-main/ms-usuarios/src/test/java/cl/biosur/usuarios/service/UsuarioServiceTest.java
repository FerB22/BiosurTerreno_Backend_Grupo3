package cl.biosur.usuarios.service;

import cl.biosur.usuarios.dto.ActualizarPerfilRequest;
import cl.biosur.usuarios.dto.RecuperarPasswordRequest;
import cl.biosur.usuarios.dto.RegistroUsuarioRequest;
import cl.biosur.usuarios.model.RolUsuario;
import cl.biosur.usuarios.model.Usuario;
import cl.biosur.usuarios.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    private UsuarioService usuarioService;

    @BeforeEach
    void setUp() {
        usuarioService = new UsuarioService(usuarioRepository);
    }

    @Test
    void resolverRolCorporativo_dominioBiosur_asignaSupervisorTerreno() {
        RolUsuario rol = usuarioService.resolverRolCorporativo("  Fernando.Barra@biosur.cl ");
        assertEquals(RolUsuario.SUPERVISOR_TERRENO, rol);
    }

    @Test
    void resolverRolCorporativo_dominioAdministracion_asignaAdministrador() {
        RolUsuario rol = usuarioService.resolverRolCorporativo("gilda.orellana@administracion.biosur.cl");
        assertEquals(RolUsuario.ADMINISTRADOR, rol);
    }

    @Test
    void resolverRolCorporativo_dominioNoAutorizado_lanzaExcepcionPorDefaultDeny() {
        assertThrows(IllegalArgumentException.class,
                () -> usuarioService.resolverRolCorporativo("intruso@gmail.com"));
    }

    @Test
    void resolverRolCorporativo_correoEnBlanco_lanzaExcepcion() {
        assertThrows(IllegalArgumentException.class,
                () -> usuarioService.resolverRolCorporativo("   "));
    }

    @Test
    void autenticarORegistrar_usuarioNuevoValido_guardaYRetornaSupervisor() {
        when(usuarioRepository.findById("nuevo.operario@biosur.cl")).thenReturn(Optional.empty());
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        Usuario resultado = usuarioService.autenticarORegistrar("nuevo.operario@biosur.cl", null);

        assertEquals("nuevo.operario@biosur.cl", resultado.getEmail());
        assertEquals("Nuevo Operario", resultado.getNombre());
        assertEquals(RolUsuario.SUPERVISOR_TERRENO, resultado.getRol());
        verify(usuarioRepository).save(any(Usuario.class));
    }

    @Test
    void autenticarORegistrar_cuentaDesactivada_lanzaIllegalStateException() {
        Usuario desactivado = new Usuario("baja@biosur.cl", "Ex Operario", RolUsuario.SUPERVISOR_TERRENO, false);
        when(usuarioRepository.findById("baja@biosur.cl")).thenReturn(Optional.of(desactivado));

        assertThrows(IllegalStateException.class,
                () -> usuarioService.autenticarORegistrar("baja@biosur.cl", null));
    }

    @Test
    void eliminarUsuario_existe_retornaTrue() {
        when(usuarioRepository.existsById("fernando.barra@biosur.cl")).thenReturn(true);

        boolean eliminado = usuarioService.eliminarUsuario("fernando.barra@biosur.cl");

        assertTrue(eliminado);
        verify(usuarioRepository).deleteById("fernando.barra@biosur.cl");
    }

    @Test
    void eliminarUsuario_noExiste_retornaFalse() {
        when(usuarioRepository.existsById("noexiste@biosur.cl")).thenReturn(false);

        assertFalse(usuarioService.eliminarUsuario("noexiste@biosur.cl"));
    }

    // --- Nuevas pruebas: Registro ---

    @Test
    void registrarUsuario_supervisorValido_guardaConPasswordHasheada() {
        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "Carlos.Mendez@biosur.cl",
                "Carlos Méndez",
                "Biosur2026",
                RolUsuario.SUPERVISOR_TERRENO
        );
        req.setTelefono("+56 9 8123 4567");
        req.setZonaOperativa("Biobío Sur");

        when(usuarioRepository.existsById("carlos.mendez@biosur.cl")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        Usuario creado = usuarioService.registrarUsuario(req);

        assertEquals("carlos.mendez@biosur.cl", creado.getEmail());
        assertEquals("Carlos Méndez", creado.getNombre());
        assertEquals(RolUsuario.SUPERVISOR_TERRENO, creado.getRol());
        assertEquals("+56 9 8123 4567", creado.getTelefono());
        assertEquals("Biobío Sur", creado.getZonaOperativa());
        assertNotNull(creado.getPasswordHash());
        assertNotEquals("Biosur2026", creado.getPasswordHash());
        assertTrue(usuarioService.verificarPassword("Biosur2026", creado.getPasswordHash()));
    }

    @Test
    void registrarUsuario_correoDuplicado_lanzaIllegalStateException() {
        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "fernando.barra@biosur.cl",
                "Fernando Barra",
                "Biosur2026",
                RolUsuario.SUPERVISOR_TERRENO
        );
        when(usuarioRepository.existsById("fernando.barra@biosur.cl")).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> usuarioService.registrarUsuario(req));
    }

    @Test
    void registrarUsuario_escalamientoRolAdministradorConDominioTerreno_lanzaIllegalArgumentException() {
        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "terreno@biosur.cl",
                "Usuario Terreno",
                "Biosur2026",
                RolUsuario.ADMINISTRADOR
        );
        when(usuarioRepository.existsById("terreno@biosur.cl")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> usuarioService.registrarUsuario(req));
    }

    @Test
    void registrarUsuario_passwordDebil_lanzaIllegalArgumentException() {
        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "nuevo@biosur.cl",
                "Usuario Nuevo",
                "debil12",
                RolUsuario.SUPERVISOR_TERRENO
        );
        when(usuarioRepository.existsById("nuevo@biosur.cl")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> usuarioService.registrarUsuario(req));
    }

    // --- Nuevas pruebas: Recuperar contraseña ---

    @Test
    void recuperarPassword_usuarioActivoYDatosValidos_actualizaHash() {
        Usuario existente = new Usuario("fernando.barra@biosur.cl", "Fernando Barra", RolUsuario.SUPERVISOR_TERRENO, true);
        when(usuarioRepository.findById("fernando.barra@biosur.cl")).thenReturn(Optional.of(existente));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        RecuperarPasswordRequest req = new RecuperarPasswordRequest(
                "fernando.barra@biosur.cl",
                "NuevaClave2026",
                "NuevaClave2026"
        );

        Usuario actualizado = usuarioService.recuperarPassword(req);

        assertNotNull(actualizado.getPasswordHash());
        assertTrue(usuarioService.verificarPassword("NuevaClave2026", actualizado.getPasswordHash()));
        verify(usuarioRepository).save(existente);
    }

    @Test
    void recuperarPassword_confirmacionNoCoincide_lanzaIllegalArgumentException() {
        RecuperarPasswordRequest req = new RecuperarPasswordRequest(
                "fernando.barra@biosur.cl",
                "NuevaClave2026",
                "OtraClave2026"
        );

        assertThrows(IllegalArgumentException.class, () -> usuarioService.recuperarPassword(req));
    }

    @Test
    void recuperarPassword_usuarioNoExiste_lanzaNoSuchElementException() {
        when(usuarioRepository.findById("fantasma@biosur.cl")).thenReturn(Optional.empty());

        RecuperarPasswordRequest req = new RecuperarPasswordRequest(
                "fantasma@biosur.cl",
                "NuevaClave2026",
                "NuevaClave2026"
        );

        assertThrows(NoSuchElementException.class, () -> usuarioService.recuperarPassword(req));
    }

    @Test
    void recuperarPassword_cuentaDesactivada_lanzaIllegalStateException() {
        Usuario inactivo = new Usuario("baja@biosur.cl", "Ex Supervisor", RolUsuario.SUPERVISOR_TERRENO, false);
        when(usuarioRepository.findById("baja@biosur.cl")).thenReturn(Optional.of(inactivo));

        RecuperarPasswordRequest req = new RecuperarPasswordRequest(
                "baja@biosur.cl",
                "NuevaClave2026",
                "NuevaClave2026"
        );

        assertThrows(IllegalStateException.class, () -> usuarioService.recuperarPassword(req));
    }

    // --- Nuevas pruebas: Actualizar perfil ---

    @Test
    void actualizarPerfil_usuarioValido_actualizaNombreTelefonoYZona() {
        Usuario existente = new Usuario("fernando.barra@biosur.cl", "Fernando", RolUsuario.SUPERVISOR_TERRENO, true);
        when(usuarioRepository.findById("fernando.barra@biosur.cl")).thenReturn(Optional.of(existente));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        ActualizarPerfilRequest req = new ActualizarPerfilRequest(
                "fernando.barra@biosur.cl",
                "Fernando Barra Silva",
                "+56 9 9988 7766",
                "Nacimiento - Los Ángeles"
        );

        Usuario actualizado = usuarioService.actualizarPerfil(req);

        assertEquals("Fernando Barra Silva", actualizado.getNombre());
        assertEquals("+56 9 9988 7766", actualizado.getTelefono());
        assertEquals("Nacimiento - Los Ángeles", actualizado.getZonaOperativa());
        verify(usuarioRepository).save(existente);
    }

    @Test
    void actualizarPerfil_usuarioNoExiste_lanzaNoSuchElementException() {
        when(usuarioRepository.findById("noexiste@biosur.cl")).thenReturn(Optional.empty());

        ActualizarPerfilRequest req = new ActualizarPerfilRequest(
                "noexiste@biosur.cl",
                "Nombre Valido",
                null,
                null
        );

        assertThrows(NoSuchElementException.class, () -> usuarioService.actualizarPerfil(req));
    }

    @Test
    void autenticarORegistrar_conPasswordRegistradaIncorrecta_lanzaIllegalStateException() {
        RegistroUsuarioRequest reg = new RegistroUsuarioRequest(
                "ana.silva@biosur.cl",
                "Ana Silva",
                "ClaveSegura1",
                RolUsuario.SUPERVISOR_TERRENO
        );
        when(usuarioRepository.existsById("ana.silva@biosur.cl")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        Usuario registrado = usuarioService.registrarUsuario(reg);

        when(usuarioRepository.findById("ana.silva@biosur.cl")).thenReturn(Optional.of(registrado));

        assertThrows(IllegalStateException.class,
                () -> usuarioService.autenticarORegistrar("ana.silva@biosur.cl", null, "ClaveErronea1"));
    }
}