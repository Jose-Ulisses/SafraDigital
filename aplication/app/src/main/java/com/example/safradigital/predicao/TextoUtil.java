package com.example.safradigital.predicao;

import java.text.Normalizer;
import java.util.Locale;

/** Utilitários de texto para buscar municípios sem diferenciar acentos ou maiúsculas. */
public final class TextoUtil {

    private TextoUtil() {
    }

    /** "São Sebastião do Paraíso" -> "sao sebastiao do paraiso". */
    public static String normalizar(String s) {
        if (s == null) return "";
        String semAcento = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return semAcento.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }
}
