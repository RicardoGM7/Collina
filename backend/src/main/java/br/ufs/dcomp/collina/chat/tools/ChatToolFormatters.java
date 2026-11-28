package br.ufs.dcomp.collina.chat.tools;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Utilitários compartilhados de formatação pt-BR, datas e normalização de texto
 * utilizados pelas ferramentas da Carollina AI e pelo roteador de módulos.
 */
public final class ChatToolFormatters {

    public static final Locale LOCALE_BR = Locale.of("pt", "BR");
    public static final ZoneId FUSO_BRASIL = ZoneId.of("America/Sao_Paulo");
    public static final DateTimeFormatter FORMATO_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter FORMATO_DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private ChatToolFormatters() {
    }

    public static String formatarMoeda(BigDecimal valor) {
        BigDecimal seguro = valor != null ? valor : BigDecimal.ZERO;
        return String.format(LOCALE_BR, "R$ %.2f", seguro);
    }

    public static String formatarData(LocalDate data) {
        return data != null ? FORMATO_DATA.format(data) : "-";
    }

    public static String formatarDataHora(Instant instante) {
        if (instante == null) return "-";
        return FORMATO_DATA_HORA.format(instante.atZone(FUSO_BRASIL));
    }

    public static String formatarDataHora(LocalDateTime dataHora) {
        return dataHora != null ? FORMATO_DATA_HORA.format(dataHora) : "-";
    }

    public static LocalDate parseDataOpcional(String valor, String nomeCampo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(valor.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Formato inválido para " + nomeCampo + ": '" + valor.trim() + "'. Use o formato YYYY-MM-DD.");
        }
    }

    public static String normalizarTexto(String texto) {
        if (texto == null) return "";
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return semAcento.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }
}
