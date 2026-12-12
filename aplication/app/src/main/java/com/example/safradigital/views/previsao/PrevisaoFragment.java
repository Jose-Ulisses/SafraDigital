package com.example.safradigital.views.previsao;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.safradigital.R;
import com.example.safradigital.views.assistente.AssistenteFragment;
import com.example.safradigital.predicao.CalculoSafra;
import com.example.safradigital.predicao.PrevisaoMunicipio;
import com.example.safradigital.predicao.PrevisaoRepository;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Predição da safra: o usuário escolhe o município da lavoura e informa a área em hectares.
 * O App usa a previsão regional do modelo Ridge (sc/ha) e calcula a produção esperada em sacas,
 * com faixa de 80%, indicador de confiabilidade e a explicação dos fatores (valores de Shapley).
 */
public class PrevisaoFragment extends Fragment {

    private static final String PREFS = "previsao_safra";
    private static final String PREF_MUNICIPIO = "municipio";
    private static final String PREF_HECTARES = "hectares";
    private static final Locale BR = Locale.forLanguageTag("pt-BR");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private PrevisaoRepository.Dados dados;
    private PrevisaoMunicipio previsaoAtual;
    private double hectaresAtual;

    private TextView tvSubtitulo;
    private TextInputLayout layoutMunicipio, layoutHectares;
    private AutoCompleteTextView inputMunicipio;
    private TextInputEditText inputHectares;
    private Button btnCalcular;
    private View containerResultado;
    private TextView tvSacas, tvDetalheCalculo, tvFaixa, tvConfiabilidade, tvConfiabilidadeDetalhe;
    private TextView tvExplicacao, tvHistorico, tvModelo;
    private WaterfallChartView grafico;
    private LinearLayout listaContribuicoes;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_previsao, container, false);

        tvSubtitulo = v.findViewById(R.id.text_previsao_subtitulo);
        layoutMunicipio = v.findViewById(R.id.layout_municipio);
        layoutHectares = v.findViewById(R.id.layout_hectares);
        inputMunicipio = v.findViewById(R.id.input_municipio);
        inputHectares = v.findViewById(R.id.input_hectares);
        btnCalcular = v.findViewById(R.id.button_calcular_previsao);
        containerResultado = v.findViewById(R.id.container_resultado);
        tvSacas = v.findViewById(R.id.text_sacas_previstas);
        tvDetalheCalculo = v.findViewById(R.id.text_detalhe_calculo);
        tvFaixa = v.findViewById(R.id.text_faixa_80);
        tvConfiabilidade = v.findViewById(R.id.text_confiabilidade);
        tvConfiabilidadeDetalhe = v.findViewById(R.id.text_confiabilidade_detalhe);
        tvExplicacao = v.findViewById(R.id.text_explicacao);
        grafico = v.findViewById(R.id.grafico_contribuicoes);
        listaContribuicoes = v.findViewById(R.id.lista_contribuicoes);
        tvHistorico = v.findViewById(R.id.text_historico);
        tvModelo = v.findViewById(R.id.text_modelo);

        btnCalcular.setEnabled(false);
        btnCalcular.setOnClickListener(b -> calcular());
        inputHectares.setOnEditorActionListener((t, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                calcular();
                return true;
            }
            return false;
        });
        inputMunicipio.setOnItemClickListener((parent, view, pos, id) -> {
            layoutMunicipio.setError(null);
            inputHectares.requestFocus();
        });

        v.findViewById(R.id.button_abrir_assistente).setOnClickListener(b -> {
            if (previsaoAtual == null) return;
            getParentFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container,
                            AssistenteFragment.newInstance(previsaoAtual.nome, hectaresAtual))
                    .addToBackStack(null)
                    .commit();
        });

        carregarDados();
        return v;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void carregarDados() {
        Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            try {
                PrevisaoRepository.Dados d = PrevisaoRepository.carregar(app);
                main.post(() -> aoCarregar(d));
            } catch (Exception e) {
                Log.e("Previsao", "Erro ao ler arquivo de previsão", e);
                main.post(() -> {
                    if (!isAdded()) return;
                    tvSubtitulo.setText(R.string.previsao_erro_carregar);
                });
            }
        });
    }

    private void aoCarregar(PrevisaoRepository.Dados d) {
        if (!isAdded() || getView() == null) return;
        dados = d;
        tvSubtitulo.setText(getString(R.string.previsao_subtitulo, d.anoSafra, d.porNome.size()));
        inputMunicipio.setAdapter(new MunicipioAdapter(requireContext(), d.nomesMunicipios()));
        btnCalcular.setEnabled(true);

        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String municipio = prefs.getString(PREF_MUNICIPIO, null);
        String hectares = prefs.getString(PREF_HECTARES, null);
        if (municipio != null && d.buscar(municipio) != null) {
            inputMunicipio.setText(municipio, false);
            if (hectares != null) {
                inputHectares.setText(hectares);
                calcular();
            }
        }
    }

    private void calcular() {
        if (dados == null) return;
        layoutMunicipio.setError(null);
        layoutHectares.setError(null);

        PrevisaoMunicipio previsao = dados.buscar(inputMunicipio.getText().toString());
        String textoHa = inputHectares.getText() == null ? "" : inputHectares.getText().toString();
        double hectares = CalculoSafra.lerHectares(textoHa);

        boolean ok = true;
        if (previsao == null) {
            layoutMunicipio.setError(getString(R.string.previsao_selecione_municipio));
            ok = false;
        }
        if (Double.isNaN(hectares)) {
            layoutHectares.setError(getString(R.string.previsao_informe_hectares));
            ok = false;
        }
        if (!ok) return;

        inputMunicipio.setText(previsao.nome, false);
        requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(PREF_MUNICIPIO, previsao.nome)
                .putString(PREF_HECTARES, textoHa.trim())
                .apply();
        esconderTeclado();
        mostrar(previsao, CalculoSafra.calcular(previsao, hectares));
    }

    private void mostrar(PrevisaoMunicipio p, CalculoSafra c) {
        previsaoAtual = p;
        hectaresAtual = c.hectares;
        containerResultado.setVisibility(View.VISIBLE);

        tvSacas.setText(getString(R.string.previsao_sacas, inteiro(c.sacasPrevistas)));
        tvDetalheCalculo.setText(getString(R.string.previsao_detalhe_calculo,
                decimal(p.previstoScHa), decimal(c.hectares), p.nome, dados.anoSafra));
        tvFaixa.setText(getString(R.string.previsao_faixa,
                inteiro(c.sacasFaixaMin), inteiro(c.sacasFaixaMax),
                decimal(p.faixaMinScHa), decimal(p.faixaMaxScHa)));

        if (p.confiabilidadeBaixa) {
            tvConfiabilidade.setText(R.string.previsao_confiabilidade_baixa);
            tvConfiabilidade.setBackgroundResource(R.drawable.bg_chip_baixa);
            tvConfiabilidade.setTextColor(ContextCompat.getColor(requireContext(), R.color.onErrorContainer));
            tvConfiabilidadeDetalhe.setText(R.string.previsao_confiabilidade_baixa_detalhe);
        } else {
            tvConfiabilidade.setText(R.string.previsao_confiabilidade_normal);
            tvConfiabilidade.setBackgroundResource(R.drawable.bg_chip_normal);
            tvConfiabilidade.setTextColor(ContextCompat.getColor(requireContext(), R.color.onPrimaryContainer));
            tvConfiabilidadeDetalhe.setText(R.string.previsao_confiabilidade_normal_detalhe);
        }

        // Explicação (valores de Shapley): média 5 anos + contribuições = previsão
        double diferenca = p.previstoScHa - p.media5AnosScHa;
        tvExplicacao.setText(getString(R.string.previsao_explicacao,
                decimal(p.media5AnosScHa), (diferenca >= 0 ? "+" : "−") + decimal(Math.abs(diferenca)),
                decimal(p.previstoScHa)));

        List<WaterfallChartView.Barra> barras = new ArrayList<>();
        barras.add(WaterfallChartView.Barra.total(getString(R.string.previsao_media_5_anos), p.media5AnosScHa));
        for (PrevisaoMunicipio.Contribuicao ct : p.contribuicoes) {
            barras.add(WaterfallChartView.Barra.variacao(rotuloCurto(ct.fator), ct.scHa));
        }
        barras.add(WaterfallChartView.Barra.total(getString(R.string.previsao_previsao), p.previstoScHa));
        grafico.setBarras(barras);

        listaContribuicoes.removeAllViews();
        adicionarLinha(getString(R.string.previsao_media_5_anos_sua_area),
                getString(R.string.previsao_valor_sacas, inteiro(c.sacasMedia5Anos)), false);
        for (int i = 0; i < c.contribuicoesSacas.size(); i++) {
            PrevisaoMunicipio.Contribuicao ct = c.contribuicoesSacas.get(i);
            String sinal = ct.scHa >= 0 ? "+" : "−";
            adicionarLinha(ct.fator, getString(R.string.previsao_valor_sacas,
                    sinal + inteiro(Math.abs(ct.scHa))), false);
        }
        adicionarLinha(getString(R.string.previsao_previsao),
                getString(R.string.previsao_valor_sacas, inteiro(c.sacasPrevistas)), true);

        StringBuilder hist = new StringBuilder();
        hist.append(getString(R.string.previsao_hist_resumo, decimal(p.safraAnteriorScHa),
                decimal(p.safra2AnosScHa), decimal(p.media5AnosScHa)));
        if (!p.historicoScHa.isEmpty()) {
            hist.append("\n\n");
            for (Map.Entry<String, Double> e : p.historicoScHa.entrySet()) {
                hist.append(e.getKey()).append(": ").append(decimal(e.getValue())).append(" sc/ha\n");
            }
        }
        tvHistorico.setText(hist.toString().trim());

        StringBuilder modelo = new StringBuilder();
        modelo.append(getString(R.string.previsao_modelo_info, dados.mesReferencia,
                decimal(dados.estimativaMgScHa), String.format(BR, "%+.1f", dados.variacaoMgPct),
                decimal(dados.mediaMg5AnosScHa), decimal(dados.erroMedioPct)));
        for (String aviso : dados.avisos) modelo.append("\n• ").append(aviso);
        modelo.append("\n• ").append(getString(R.string.previsao_aviso_lspa));
        tvModelo.setText(modelo.toString());
    }

    private void adicionarLinha(String rotulo, String valor, boolean destaque) {
        View linha = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_contribuicao, listaContribuicoes, false);
        TextView tvRotulo = linha.findViewById(R.id.text_contribuicao_fator);
        TextView tvValor = linha.findViewById(R.id.text_contribuicao_valor);
        tvRotulo.setText(rotulo);
        tvValor.setText(valor);
        if (destaque) {
            tvRotulo.setTypeface(tvRotulo.getTypeface(), android.graphics.Typeface.BOLD);
            tvValor.setTypeface(tvValor.getTypeface(), android.graphics.Typeface.BOLD);
            tvValor.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary));
        }
        listaContribuicoes.addView(linha);
    }

    private String rotuloCurto(String fator) {
        String f = fator.toLowerCase(Locale.ROOT);
        if (f.contains("anterior")) return getString(R.string.previsao_fator_safra_anterior);
        if (f.contains("bienalidade")) return getString(R.string.previsao_fator_bienalidade);
        if (f.contains("ibge") || f.contains("minas")) return getString(R.string.previsao_fator_ibge);
        if (f.contains("ajuste")) return getString(R.string.previsao_fator_ajuste);
        return fator;
    }

    private void esconderTeclado() {
        View foco = requireActivity().getCurrentFocus();
        if (foco != null) {
            InputMethodManager imm = (InputMethodManager)
                    requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(foco.getWindowToken(), 0);
            foco.clearFocus();
        }
    }

    private static String inteiro(double v) {
        return String.format(BR, "%,.0f", v);
    }

    private static String decimal(double v) {
        return String.format(BR, "%,.1f", v);
    }
}
