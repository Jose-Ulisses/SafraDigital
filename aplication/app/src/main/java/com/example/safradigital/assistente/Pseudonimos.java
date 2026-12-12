package com.example.safradigital.assistente;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Identifica os funcionários por códigos (F1, F2, ...) para que os nomes não sejam enviados ao
 * modelo de linguagem. Os nomes citados na pergunta viram códigos antes do envio e os códigos da
 * resposta voltam a ser nomes apenas no aparelho.
 */
public class Pseudonimos {

    private final Map<String, String> codigoPorId = new LinkedHashMap<>();
    private final Map<String, String> nomePorCodigo = new LinkedHashMap<>();

    public Pseudonimos(List<DadosSafraUsuario.Funcionario> funcionarios) {
        int n = 1;
        for (DadosSafraUsuario.Funcionario f : funcionarios) {
            String codigo = "F" + n++;
            codigoPorId.put(f.id, codigo);
            nomePorCodigo.put(codigo, f.nome == null ? codigo : f.nome.trim());
        }
    }

    public String codigo(String idFuncionario) {
        String c = codigoPorId.get(idFuncionario);
        return c != null ? c : "F?";
    }

    /** Troca os nomes dos funcionários na pergunta pelos códigos (sem diferenciar acentos/maiúsculas). */
    public String anonimizar(String texto) {
        if (texto == null) return "";
        // Nomes mais longos primeiro: "João Pedro" antes de "João"
        List<Map.Entry<String, String>> porNome = new ArrayList<>(nomePorCodigo.entrySet());
        porNome.sort(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getValue().length()).reversed());
        String resultado = texto;
        for (Map.Entry<String, String> e : porNome) {
            String nome = e.getValue();
            if (nome.isEmpty()) continue;
            Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])" + padraoSemAcento(nome) + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            resultado = p.matcher(resultado).replaceAll(Matcher.quoteReplacement(e.getKey()));
        }
        return resultado;
    }

    /** Troca os códigos (F1, F2...) da resposta pelos nomes reais. */
    public String restaurar(String texto) {
        if (texto == null) return "";
        Matcher m = Pattern.compile("\\bF(\\d+)\\b").matcher(texto);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String nome = nomePorCodigo.get("F" + m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(nome != null ? nome : m.group()));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Expressão que casa o nome com ou sem acentos ("Joao" casa "João"). */
    private static String padraoSemAcento(String nome) {
        StringBuilder sb = new StringBuilder();
        for (char ch : TextoBase.semAcento(nome).toCharArray()) {
            String grupo = TextoBase.variantes(ch);
            if (grupo != null) sb.append('[').append(grupo).append(']');
            else if (Character.isWhitespace(ch)) sb.append("\\s+");
            else sb.append(Pattern.quote(String.valueOf(ch)));
        }
        return sb.toString();
    }

    /** Utilitários de acentuação. */
    static final class TextoBase {
        private TextoBase() {
        }

        static String semAcento(String s) {
            return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        }

        static String variantes(char c) {
            switch (Character.toLowerCase(c)) {
                case 'a': return "aáàâãäAÁÀÂÃÄ";
                case 'e': return "eéèêëEÉÈÊË";
                case 'i': return "iíìîïIÍÌÎÏ";
                case 'o': return "oóòôõöOÓÒÔÕÖ";
                case 'u': return "uúùûüUÚÙÛÜ";
                case 'c': return "cçCÇ";
                case 'n': return "nñNÑ";
                default: return null;
            }
        }
    }
}
