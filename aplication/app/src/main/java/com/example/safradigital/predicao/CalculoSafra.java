package com.example.safradigital.predicao;

import java.util.ArrayList;
import java.util.List;

/**
 * Converte a previsão regional (sc/ha) em produção da lavoura do usuário (sacas),
 * a partir da área informada em hectares. Ex.: 26,7 sc/ha x 100 ha = 2.670 sacas.
 */
public final class CalculoSafra {

    public final double hectares;
    public final double sacasPrevistas;
    public final double sacasFaixaMin;
    public final double sacasFaixaMax;
    public final double sacasMedia5Anos;
    /** Contribuição de cada fator em sacas para a área informada (soma + média 5 anos = previsto). */
    public final List<PrevisaoMunicipio.Contribuicao> contribuicoesSacas;

    private CalculoSafra(PrevisaoMunicipio p, double hectares) {
        this.hectares = hectares;
        this.sacasPrevistas = p.previstoScHa * hectares;
        this.sacasFaixaMin = p.faixaMinScHa * hectares;
        this.sacasFaixaMax = p.faixaMaxScHa * hectares;
        this.sacasMedia5Anos = p.media5AnosScHa * hectares;
        List<PrevisaoMunicipio.Contribuicao> lista = new ArrayList<>();
        for (PrevisaoMunicipio.Contribuicao c : p.contribuicoes) {
            lista.add(new PrevisaoMunicipio.Contribuicao(c.fator, c.scHa * hectares));
        }
        this.contribuicoesSacas = lista;
    }

    public static CalculoSafra calcular(PrevisaoMunicipio previsao, double hectares) {
        if (previsao == null) throw new IllegalArgumentException("Previsão do município ausente");
        if (!(hectares > 0) || Double.isInfinite(hectares)) {
            throw new IllegalArgumentException("A área deve ser maior que zero");
        }
        return new CalculoSafra(previsao, hectares);
    }

    /** Lê a área digitada aceitando vírgula ou ponto decimal ("12,5" ou "12.5"). Retorna NaN se inválida. */
    public static double lerHectares(String texto) {
        if (texto == null) return Double.NaN;
        String t = texto.trim().replace(" ", "");
        if (t.isEmpty()) return Double.NaN;
        if (t.contains(",")) {
            t = t.replace(".", "").replace(",", ".");   // "1.250,5" -> "1250.5"
        }
        try {
            double v = Double.parseDouble(t);
            return v > 0 && !Double.isInfinite(v) ? v : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
