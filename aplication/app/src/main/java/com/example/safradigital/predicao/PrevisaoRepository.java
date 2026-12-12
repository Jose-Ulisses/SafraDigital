package com.example.safradigital.predicao;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lê o arquivo de previsão gerado a cada safra pelo script Predicition/prever_safra.py
 * (assets/previsao_safra.json) e o mantém em memória.
 */
public final class PrevisaoRepository {

    private static final String ARQUIVO = "previsao_safra.json";
    private static volatile Dados cache;

    /** Conteúdo do arquivo de previsão. */
    public static final class Dados {
        public final int anoSafra;
        public final String mesReferencia;
        public final double estimativaMgScHa;
        public final double mediaMg5AnosScHa;
        public final double variacaoMgPct;
        public final double erroMedioPct;
        public final String tipoModelo;
        public final List<String> avisos;
        /** Municípios ordenados por nome. */
        public final Map<String, PrevisaoMunicipio> porNome;

        Dados(int anoSafra, String mesReferencia, double estimativaMgScHa, double mediaMg5AnosScHa,
              double variacaoMgPct, double erroMedioPct, String tipoModelo, List<String> avisos,
              Map<String, PrevisaoMunicipio> porNome) {
            this.anoSafra = anoSafra;
            this.mesReferencia = mesReferencia;
            this.estimativaMgScHa = estimativaMgScHa;
            this.mediaMg5AnosScHa = mediaMg5AnosScHa;
            this.variacaoMgPct = variacaoMgPct;
            this.erroMedioPct = erroMedioPct;
            this.tipoModelo = tipoModelo;
            this.avisos = avisos;
            this.porNome = porNome;
        }

        public List<String> nomesMunicipios() {
            return new ArrayList<>(porNome.keySet());
        }

        /** Busca pelo nome, ignorando maiúsculas e acentos. */
        public PrevisaoMunicipio buscar(String nome) {
            if (nome == null) return null;
            PrevisaoMunicipio exato = porNome.get(nome.trim());
            if (exato != null) return exato;
            String alvo = TextoUtil.normalizar(nome);
            for (PrevisaoMunicipio p : porNome.values()) {
                if (TextoUtil.normalizar(p.nome).equals(alvo)) return p;
            }
            return null;
        }
    }

    private PrevisaoRepository() {
    }

    /** Carrega (uma vez) o arquivo de previsão. Faça a chamada fora da thread principal. */
    public static Dados carregar(Context context) throws IOException, JSONException {
        Dados d = cache;
        if (d == null) {
            synchronized (PrevisaoRepository.class) {
                d = cache;
                if (d == null) {
                    d = parse(new JSONObject(lerAsset(context)));
                    cache = d;
                }
            }
        }
        return d;
    }

    private static String lerAsset(Context context) throws IOException {
        try (InputStream in = context.getApplicationContext().getAssets().open(ARQUIVO)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static Dados parse(JSONObject raiz) throws JSONException {
        JSONObject mg = raiz.getJSONObject("estimativa_mg");
        JSONObject modelo = raiz.getJSONObject("modelo");

        List<String> avisos = new ArrayList<>();
        JSONArray av = raiz.optJSONArray("avisos");
        if (av != null) {
            for (int i = 0; i < av.length(); i++) avisos.add(av.getString(i));
        }

        Map<String, PrevisaoMunicipio> porNome = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        JSONObject municipios = raiz.getJSONObject("municipios");
        Iterator<String> codigos = municipios.keys();
        while (codigos.hasNext()) {
            String codigo = codigos.next();
            PrevisaoMunicipio p = parseMunicipio(codigo, municipios.getJSONObject(codigo));
            porNome.put(p.nome, p);
        }

        return new Dados(
                raiz.getInt("ano_safra"),
                mg.optString("mes_referencia", ""),
                mg.getDouble("rendimento_estimado_sc_ha"),
                mg.getDouble("media_5_anos_sc_ha"),
                mg.getDouble("variacao_pct"),
                modelo.optDouble("erro_medio_esperado_pct", Double.NaN),
                modelo.optString("tipo", "Ridge"),
                Collections.unmodifiableList(avisos),
                Collections.unmodifiableMap(porNome));
    }

    private static PrevisaoMunicipio parseMunicipio(String codigo, JSONObject m) throws JSONException {
        JSONArray faixa = m.getJSONArray("faixa_80_sc_ha");

        List<PrevisaoMunicipio.Contribuicao> contrib = new ArrayList<>();
        JSONArray cs = m.getJSONArray("contribuicoes_sc_ha");
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.getJSONObject(i);
            contrib.add(new PrevisaoMunicipio.Contribuicao(c.getString("fator"), c.getDouble("sc_ha")));
        }

        LinkedHashMap<String, Double> hist = new LinkedHashMap<>();
        JSONObject h = m.optJSONObject("historico_sc_ha");
        if (h != null) {
            Map<String, Double> ordenado = new TreeMap<>();
            Iterator<String> anos = h.keys();
            while (anos.hasNext()) {
                String ano = anos.next();
                ordenado.put(ano, h.getDouble(ano));
            }
            hist.putAll(ordenado);
        }

        return new PrevisaoMunicipio(
                codigo,
                m.getString("nome"),
                m.getDouble("previsto_sc_ha"),
                faixa.getDouble(0),
                faixa.getDouble(1),
                m.getDouble("media_5_anos_sc_ha"),
                m.getDouble("safra_anterior_sc_ha"),
                m.getDouble("safra_2_anos_sc_ha"),
                m.optDouble("area_colhida_ano_anterior_ha", 0),
                contrib,
                "baixa".equalsIgnoreCase(m.optString("confiabilidade")),
                hist);
    }
}
