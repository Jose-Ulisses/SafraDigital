package com.example.safradigital.assistente;

import com.example.safradigital.predicao.CalculoSafra;
import com.example.safradigital.predicao.PrevisaoMunicipio;
import com.example.safradigital.predicao.PrevisaoRepository;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Monta o contexto estruturado (JSON) enviado ao modelo a cada pergunta (Seção 4.5 do relatório):
 * rendimento previsto, faixa de 80%, confiabilidade, contribuições de Shapley, histórico recente do
 * município e um resumo dos dados do usuário (colheita por talhão e por funcionário, valores do acerto).
 * Funcionários aparecem só por códigos (F1, F2, ...).
 */
public final class ContextoAssistente {

    private ContextoAssistente() {
    }

    public static JSONObject montar(PrevisaoRepository.Dados dados, PrevisaoMunicipio p, CalculoSafra c,
                                    DadosSafraUsuario u, Pseudonimos pseudonimos) throws JSONException {
        JSONObject raiz = new JSONObject();
        raiz.put("previsao", previsao(dados, p, c));
        raiz.put("estimativa_ibge_minas_gerais", new JSONObject()
                .put("mes_referencia", dados.mesReferencia)
                .put("rendimento_estimado_sc_ha", r1(dados.estimativaMgScHa))
                .put("media_5_anos_sc_ha", r1(dados.mediaMg5AnosScHa))
                .put("variacao_pct", r1(dados.variacaoMgPct)));
        raiz.put("modelo", new JSONObject()
                .put("tipo", "Regressão Ridge com 3 fatores (safra anterior, safra de 2 anos atrás e estimativa do IBGE para MG)")
                .put("fontes", "IBGE: Produção Agrícola Municipal (Tabela 1613) e LSPA (Tabela 6588)")
                .put("erro_medio_esperado_pct", r1(dados.erroMedioPct))
                .put("faixa_confianca_pct", 80)
                .put("limitacoes", new JSONArray(dados.avisos)
                        .put("A previsão acompanha a estimativa do IBGE para Minas Gerais; se ela for revisada, a previsão muda.")));
        raiz.put("dados_do_usuario", dadosUsuario(u, pseudonimos));
        return raiz;
    }

    private static JSONObject previsao(PrevisaoRepository.Dados d, PrevisaoMunicipio p, CalculoSafra c)
            throws JSONException {
        JSONObject o = new JSONObject();
        o.put("ano_safra", d.anoSafra);
        o.put("municipio", p.nome + " (MG)");
        o.put("unidade_produtividade", "sacas de 60 kg por hectare (sc/ha)");
        o.put("rendimento_previsto_sc_ha", r1(p.previstoScHa));
        o.put("faixa_80_sc_ha", new JSONArray().put(r1(p.faixaMinScHa)).put(r1(p.faixaMaxScHa)));
        o.put("area_informada_ha", r2(c.hectares));
        o.put("producao_prevista_sacas", Math.round(c.sacasPrevistas));
        o.put("faixa_80_sacas", new JSONArray().put(Math.round(c.sacasFaixaMin)).put(Math.round(c.sacasFaixaMax)));
        o.put("confiabilidade", p.confiabilidadeBaixa ? "baixa" : "normal");
        o.put("motivo_confiabilidade", p.confiabilidadeBaixa
                ? "Município com menos de 200 ha colhidos no ano anterior ou com dados do IBGE repetidos de um ano para outro."
                : "Área colhida suficiente e dados do IBGE atualizados.");
        o.put("media_5_anos_sc_ha", r1(p.media5AnosScHa));
        o.put("diferenca_sobre_media_sc_ha", r1(p.previstoScHa - p.media5AnosScHa));
        o.put("safra_ano_anterior_sc_ha", r1(p.safraAnteriorScHa));
        o.put("safra_2_anos_atras_sc_ha", r1(p.safra2AnosScHa));
        o.put("area_colhida_municipio_ano_anterior_ha", Math.round(p.areaColhidaAnoAnteriorHa));

        JSONArray contrib = new JSONArray();
        for (int i = 0; i < p.contribuicoes.size(); i++) {
            PrevisaoMunicipio.Contribuicao ct = p.contribuicoes.get(i);
            contrib.put(new JSONObject()
                    .put("fator", ct.fator)
                    .put("sc_ha", r1(ct.scHa))
                    .put("sacas_na_area_informada", Math.round(c.contribuicoesSacas.get(i).scHa)));
        }
        o.put("contribuicoes_shapley", contrib);
        o.put("explicacao_contribuicoes",
                "A previsão parte da média dos últimos 5 anos do município; cada fator soma ou subtrai sc/ha até chegar ao rendimento previsto.");

        JSONObject hist = new JSONObject();
        for (Map.Entry<String, Double> e : p.historicoScHa.entrySet()) hist.put(e.getKey(), r1(e.getValue()));
        o.put("historico_municipio_sc_ha", hist);
        return o;
    }

    private static JSONObject dadosUsuario(DadosSafraUsuario u, Pseudonimos ps) throws JSONException {
        Map<String, DadosSafraUsuario.Talhao> talhaoPorId = new LinkedHashMap<>();
        for (DadosSafraUsuario.Talhao t : u.talhoes) talhaoPorId.put(t.id, t);
        Map<String, String> lavouraPorId = new LinkedHashMap<>();
        for (DadosSafraUsuario.Lavoura l : u.lavouras) lavouraPorId.put(l.id, l.nome);

        // Sacas por talhão
        Map<String, Double> sacasTalhao = new LinkedHashMap<>();
        double totalSacas = 0;
        for (DadosSafraUsuario.Colheita col : u.colheitas) {
            sacasTalhao.merge(col.idTalhao, col.sacas, Double::sum);
            totalSacas += col.sacas;
        }

        JSONArray lavouras = new JSONArray();
        for (DadosSafraUsuario.Lavoura l : u.lavouras) {
            JSONArray talhoes = new JSONArray();
            double totalLavoura = 0;
            for (DadosSafraUsuario.Talhao t : u.talhoes) {
                if (!l.id.equals(t.idLavoura)) continue;
                double s = sacasTalhao.getOrDefault(t.id, 0.0);
                totalLavoura += s;
                talhoes.put(new JSONObject()
                        .put("talhao", t.nome)
                        .put("sacas_colhidas", r2(s))
                        .put("valor_pago_por_saca_reais", r2(t.valorPorSaca)));
            }
            lavouras.put(new JSONObject()
                    .put("lavoura", l.nome)
                    .put("sacas_colhidas", r2(totalLavoura))
                    .put("talhoes", talhoes));
        }

        // Colheita e acerto por funcionário: Total = soma(q_i * p_i)
        JSONArray funcionarios = new JSONArray();
        double totalAcerto = 0;
        for (DadosSafraUsuario.Funcionario f : u.funcionarios) {
            Map<String, Double> porTalhao = new LinkedHashMap<>();
            for (DadosSafraUsuario.Colheita col : u.colheitas) {
                if (f.id.equals(col.idFuncionario)) porTalhao.merge(col.idTalhao, col.sacas, Double::sum);
            }
            JSONArray itens = new JSONArray();
            double sacasF = 0, valorF = 0;
            for (Map.Entry<String, Double> e : porTalhao.entrySet()) {
                DadosSafraUsuario.Talhao t = talhaoPorId.get(e.getKey());
                double preco = t != null ? t.valorPorSaca : 0;
                double valor = e.getValue() * preco;
                sacasF += e.getValue();
                valorF += valor;
                itens.put(new JSONObject()
                        .put("lavoura", t != null ? lavouraPorId.getOrDefault(t.idLavoura, "?") : "?")
                        .put("talhao", t != null ? t.nome : "?")
                        .put("sacas", r2(e.getValue()))
                        .put("valor_por_saca_reais", r2(preco))
                        .put("valor_reais", r2(valor)));
            }
            totalAcerto += valorF;
            funcionarios.put(new JSONObject()
                    .put("codigo", ps.codigo(f.id))
                    .put("sacas_colhidas", r2(sacasF))
                    .put("acerto_total_reais", r2(valorF))
                    .put("por_talhao", itens));
        }

        return new JSONObject()
                .put("total_sacas_colhidas", r2(totalSacas))
                .put("total_acerto_reais", r2(totalAcerto))
                .put("numero_registros_colheita", u.colheitas.size())
                .put("lavouras", lavouras)
                .put("funcionarios", funcionarios);
    }

    private static double r1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
