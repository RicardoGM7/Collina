package br.ufs.dcomp.collina.chat.tools;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class ChatPermissoesToolsTest {

    @Test
    void verificaPreAuthorizeDeCadaModuloConformeMatrizDeRoles() throws NoSuchMethodException {
        assertEquals("hasAnyRole('ADMIN', 'RECEPCAO')",
                preAuthorizeClasse(AdminCadastrosChatTools.class));
        assertEquals("hasAnyRole('ADMIN', 'RECEPCAO')",
                preAuthorizeClasse(AdminEspacosChatTools.class));
        assertEquals("hasAnyRole('ADMIN', 'FINANCEIRO')",
                preAuthorizeClasse(AdminFinanceiroChatTools.class));
        assertEquals("hasAnyRole('ADMIN', 'ESTOQUE')",
                preAuthorizeClasse(AdminEstoqueChatTools.class));
        assertEquals("hasAnyRole('ADMIN', 'ESTOQUE')",
                preAuthorizeClasse(PedidoChatTools.class));

        // Operações administrativas exclusivas de ADMIN (mesmo em beans compartilhados com RECEPCAO)
        assertEquals("hasRole('ADMIN')", preAuthorizeMetodo(
                AdminCadastrosChatTools.class.getDeclaredMethod("listarUsuariosSistema", String.class, String.class)));
        assertEquals("hasRole('ADMIN')", preAuthorizeMetodo(
                AdminEspacosChatTools.class.getDeclaredMethod("adicionarBlocoHorario", String.class, String.class, String.class, String.class)));
        assertEquals("hasRole('ADMIN')", preAuthorizeMetodo(
                AdminEspacosChatTools.class.getDeclaredMethod("removerBlocoHorario", String.class, Integer.class)));

        // Nenhuma classe de tools pode liberar ASSOCIADO
        for (Class<?> clazz : new Class<?>[]{
                AdminCadastrosChatTools.class,
                AdminEspacosChatTools.class,
                AdminFinanceiroChatTools.class,
                AdminEstoqueChatTools.class,
                PedidoChatTools.class
        }) {
            String expr = preAuthorizeClasse(clazz);
            assertFalse(expr.contains("ASSOCIADO"), clazz.getSimpleName() + " não deve permitir ASSOCIADO");
            assertTrue(expr.contains("ADMIN"), clazz.getSimpleName() + " deve manter acesso de ADMIN");
        }
    }

    private String preAuthorizeClasse(Class<?> clazz) {
        PreAuthorize ann = clazz.getAnnotation(PreAuthorize.class);
        assertNotNull(ann, clazz.getSimpleName() + " deve ter @PreAuthorize");
        return ann.value();
    }

    private String preAuthorizeMetodo(Method method) {
        PreAuthorize ann = method.getAnnotation(PreAuthorize.class);
        assertNotNull(ann, method.getName() + " deve ter @PreAuthorize");
        return ann.value();
    }
}
