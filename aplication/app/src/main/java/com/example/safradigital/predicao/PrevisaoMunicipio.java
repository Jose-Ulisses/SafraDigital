package com.example.safradigital.predicao;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Previsão regional de um município, como gerada pelo script Predicition/prever_safra.py
 * (regressão Ridge em painel de municípios de MG). Valores em sacas de 60 kg por hectare (sc/ha).
 *
 * previsto = media5 * exp(b0 + b1*ln(R1/media5) + b2*ln(R2/media5) + b3*ln(E/Ē))
 * e media5 + soma(contribuicoes) = previsto (valores de Shapley).
 */
public class PrevisaoMunicipio {

    public static class Contribuicao {
        public final String fator;
        public final double scHa;

        public Contribuicao(String fator, double scHa) {
            this.fator = fator;
            this.scHa = scHa;
        }
    }

    public final String codigoIbge;
    public final String nome;
    public final double previstoScHa;
    public final double faixaMinScHa;
    public final double faixaMaxScHa;
    public final double media5AnosScHa;
    public final double safraAnteriorScHa;
    public final double safra2AnosScHa;
    public final double areaColhidaAnoAnteriorHa;
    public final List<Contribuicao> contribuicoes;
    public final boolean confiabilidadeBaixa;
    public final Map<String, Double> historicoScHa;

    public PrevisaoMunicipio(String codigoIbge, String nome, double previstoScHa,
                             double faixaMinScHa, double faixaMaxScHa, double media5AnosScHa,
                             double safraAnteriorScHa, double safra2AnosScHa,
                             double areaColhidaAnoAnteriorHa, List<Contribuicao> contribuicoes,
                             boolean confiabilidadeBaixa, LinkedHashMap<String, Double> historicoScHa) {
        this.codigoIbge = codigoIbge;
        this.nome = nome;
        this.previstoScHa = previstoScHa;
        this.faixaMinScHa = faixaMinScHa;
        this.faixaMaxScHa = faixaMaxScHa;
        this.media5AnosScHa = media5AnosScHa;
        this.safraAnteriorScHa = safraAnteriorScHa;
        this.safra2AnosScHa = safra2AnosScHa;
        this.areaColhidaAnoAnteriorHa = areaColhidaAnoAnteriorHa;
        this.contribuicoes = Collections.unmodifiableList(contribuicoes);
        this.confiabilidadeBaixa = confiabilidadeBaixa;
        this.historicoScHa = Collections.unmodifiableMap(historicoScHa);
    }
}
