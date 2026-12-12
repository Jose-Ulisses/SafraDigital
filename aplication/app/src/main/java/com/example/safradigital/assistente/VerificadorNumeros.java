package com.example.safradigital.assistente;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Confere se todo número citado na resposta do assistente consta do contexto enviado ao modelo
 * (medida contra alucinação descrita no relatório). Números pequenos (0 a 10), que costumam ser
 * contagens ("2 anos", "5 anos"), são ignorados.
 */
public final class VerificadorNumeros {

    // 1.234.567,89 | 26,7 | 26.7 | 2670
    private static final Pattern NUMERO = Pattern.compile(
            "(?<![\\d.,\\p{L}])(\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?|\\d+,\\d+|\\d+\\.\\d+|\\d+)(?![\\d])");
    private static final double TOLERANCIA = 0.051;   // arredondamento para 1 casa decimal

    private VerificadorNumeros() {
    }

    /** Números da resposta que não aparecem no contexto (como foram escritos na resposta). */
    public static List<String> naoEncontrados(String resposta, JSONObject contexto) {
        Set<Double> conhecidos = new LinkedHashSet<>();
        coletar(contexto, conhecidos);
        List<String> faltando = new ArrayList<>();
        Matcher m = NUMERO.matcher(resposta == null ? "" : resposta);
        while (m.find()) {
            String bruto = m.group(1);
            double v = interpretar(bruto);
            if (Double.isNaN(v) || v <= 10) continue;
            if (!contem(conhecidos, v) && !faltando.contains(bruto)) faltando.add(bruto);
        }
        return faltando;
    }

    static double interpretar(String s) {
        try {
            if (s.matches("\\d{1,3}(\\.\\d{3})+(,\\d+)?")) {
                return Double.parseDouble(s.replace(".", "").replace(",", "."));
            }
            return Double.parseDouble(s.replace(",", "."));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static boolean contem(Set<Double> conhecidos, double v) {
        for (double c : conhecidos) {
            double tol = Math.max(TOLERANCIA, Math.abs(c) * 0.0005);   // 2.670 ~ 2.670,4
            if (Math.abs(c - v) <= tol) return true;
        }
        return false;
    }

    private static void coletar(Object no, Set<Double> saida) {
        if (no instanceof JSONObject) {
            JSONObject o = (JSONObject) no;
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.matches("\\d{4}")) saida.add(Double.parseDouble(k));   // anos do histórico
                coletar(o.opt(k), saida);
            }
        } else if (no instanceof JSONArray) {
            JSONArray a = (JSONArray) no;
            for (int i = 0; i < a.length(); i++) coletar(a.opt(i), saida);
        } else if (no instanceof Number) {
            double d = ((Number) no).doubleValue();
            saida.add(d);
            saida.add(Math.abs(d));
        } else if (no instanceof String) {
            Matcher m = NUMERO.matcher((String) no);
            while (m.find()) {
                double d = interpretar(m.group(1));
                if (!Double.isNaN(d)) saida.add(d);
            }
        }
    }
}
