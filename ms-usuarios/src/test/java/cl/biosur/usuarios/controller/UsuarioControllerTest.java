package cl.biosur.usuarios.controller;

import cl.biosur.usuarios.dto.ActualizarPerfilRequest;
import cl.biosur.usuarios.dto.RecuperarPasswordRequest;
import cl.biosur.usuarios.dto.RegistroUsuarioRequest;
import cl.biosur.usuarios.model.RolUsuario;
import cl.biosur.usuarios.model.Usuario;
import cl.biosur.usuarios.service.UsuarioService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.NoSuchElementException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UsuarioControllerTest {

    private MockMvc mockMvc;

    private ObjectMapper objectMapper;

    @Mock
    private UsuarioService usuarioService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(new UsuarioController(usuarioService)).build();
    }

    @Test
    void registrar_datosValidos_retorna201YSinPasswordHash() throws Exception {
        Usuario creado = new Usuario("nuevo@biosur.cl", "Nuevo Supervisor", RolUsuario.SUPERVISOR_TERRENO, true);
        creado.setPasswordHash("salt:hashSecreto");
        creado.setTelefono("+56 9 1234 5678");
        creado.setZonaOperativa("Biobío");

        when(usuarioService.registrarUsuario(any(RegistroUsuarioRequest.class))).thenReturn(creado);

        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "nuevo@biosur.cl",
                "Nuevo Supervisor",
                "Biosur2026",
                RolUsuario.SUPERVISOR_TERRENO
        );

        mockMvc.perform(post("/api/usuarios/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("nuevo@biosur.cl"))
                .andExpect(jsonPath("$.rol").value("SUPERVISOR_TERRENO"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void registrar_correoDuplicado_retorna409Conflict() throws Exception {
        when(usuarioService.registrarUsuario(any(RegistroUsuarioRequest.class)))
                .thenThrow(new IllegalStateException("Ya existe una cuenta registrada"));

        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "duplicado@biosur.cl",
                "Usuario Duplicado",
                "Biosur2026",
                RolUsuario.SUPERVISOR_TERRENO
        );

        mockMvc.perform(post("/api/usuarios/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void registrar_passwordMuyCorta_retorna400BadRequest() throws Exception {
        RegistroUsuarioRequest req = new RegistroUsuarioRequest(
                "corto@biosur.cl",
                "Usuario Corto",
                "123",
                RolUsuario.SUPERVISOR_TERRENO
        );

        mockMvc.perform(post("/api/usuarios/registro")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void recuperarPassword_datosValidos_retorna200Ok() throws Exception {
        Usuario actualizado = new Usuario("fernando.barra@biosur.cl", "Fernando Barra", RolUsuario.SUPERVISOR_TERRENO, true);
        when(usuarioService.recuperarPassword(any(RecuperarPasswordRequest.class))).thenReturn(actualizado);

        RecuperarPasswordRequest req = new RecuperarPasswordRequest(
                "fernando.barra@biosur.cl",
                "ClaveNueva2026",
                "ClaveNueva2026"
        );

        mockMvc.perform(put("/api/usuarios/recuperar-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensaje").value("Contraseña restablecida correctamente"))
                .andExpect(jsonPath("$.email").value("fernando.barra@biosur.cl"));
    }

    @Test
    void recuperarPassword_usuarioNoEncontrado_retorna404NotFound() throws Exception {
        when(usuarioService.recuperarPassword(any(RecuperarPasswordRequest.class)))
                .thenThrow(new NoSuchElementException("Usuario no encontrado"));

        RecuperarPasswordRequest req = new RecuperarPasswordRequest(
                "desconocido@biosur.cl",
                "ClaveNueva2026",
                "ClaveNueva2026"
        );

        mockMvc.perform(put("/api/usuarios/recuperar-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void actualizarPerfil_datosValidos_retorna200OkConUsuarioActualizado() throws Exception {
        Usuario actualizado = new Usuario("fernando.barra@biosur.cl", "Fernando Barra Silva", RolUsuario.SUPERVISOR_TERRENO, true);
        actualizado.setTelefono("+56 9 7777 8888");
        actualizado.setZonaOperativa("Arauco");

        when(usuarioService.actualizarPerfil(any(ActualizarPerfilRequest.class))).thenReturn(actualizado);

        ActualizarPerfilRequest req = new ActualizarPerfilRequest(
                "fernando.barra@biosur.cl",
                "Fernando Barra Silva",
                "+56 9 7777 8888",
                "Arauco"
        );

        mockMvc.perform(put("/api/usuarios/perfil")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Fernando Barra Silva"))
                .andExpect(jsonPath("$.telefono").value("+56 9 7777 8888"))
                .andExpect(jsonPath("$.zonaOperativa").value("Arauco"));
    }

    @Test
    void actualizarPerfil_usuarioNoExiste_retorna404NotFound() throws Exception {
        when(usuarioService.actualizarPerfil(any(ActualizarPerfilRequest.class)))
                .thenThrow(new NoSuchElementException("No existe una cuenta registrada"));

        ActualizarPerfilRequest req = new ActualizarPerfilRequest(
                "noexiste@biosur.cl",
                "Nombre Valido",
                null,
                null
        );

        mockMvc.perform(put("/api/usuarios/perfil")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }
}