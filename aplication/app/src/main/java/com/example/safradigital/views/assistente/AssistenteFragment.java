package com.example.safradigital.views.assistente;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.safradigital.R;
import com.example.safradigital.assistente.AssistenteGemini;
import com.example.safradigital.assistente.ContextoAssistente;
import com.example.safradigital.assistente.DadosSafraUsuario;
import com.example.safradigital.assistente.DadosUsuarioRepository;
import com.example.safradigital.assistente.Pseudonimos;
import com.example.safradigital.assistente.VerificadorNumeros;
import com.example.safradigital.predicao.CalculoSafra;
import com.example.safradigital.predicao.PrevisaoMunicipio;
import com.example.safradigital.predicao.PrevisaoRepository;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.ai.type.APINotConfiguredException;
import com.google.firebase.ai.type.InvalidAPIKeyException;
import com.google.firebase.ai.type.PermissionMissingException;
import com.google.firebase.ai.type.PromptBlockedException;
import com.google.firebase.ai.type.QuotaExceededException;
import com.google.firebase.ai.type.RequestTimeoutException;
import com.google.firebase.ai.type.ResponseStoppedException;
import com.google.firebase.ai.type.ServerException;
import com.google.firebase.ai.type.ServiceDisabledException;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Assistente (LLM) para tirar dúvidas sobre a previsão e sobre os dados da safra do usuário.
 * Os números da previsão ficam fixos no topo da tela, mostrados pelo próprio App,
 * independentemente do texto gerado pelo modelo.
 */
public class AssistenteFragment extends Fragment {

    private static final String ARG_MUNICIPIO = "municipio";
    private static final String ARG_HECTARES = "hectares";
    private static final Locale BR = Locale.forLanguageTag("pt-BR");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<AssistenteGemini.Troca> historico = new ArrayList<>();

    private String nomeMunicipio;
    private double hectares;

    private PrevisaoRepository.Dados dadosPrevisao;
    private PrevisaoMunicipio previsao;
    private CalculoSafra calculo;
    private DadosSafraUsuario dadosUsuario;
    private Pseudonimos pseudonimos;
    private AssistenteGemini assistente;
    private boolean aguardando;

    private TextView tvResumo, tvStatus;
    private LinearLayout listaMensagens;
    private ScrollView scroll;
    private EditText inputPergunta;
    private MaterialButton btnEnviar;
    private ChipGroup sugestoes;

    public static AssistenteFragment newInstance(String municipio, double hectares) {
        AssistenteFragment f = new AssistenteFragment();
        Bundle b = new Bundle();
        b.putString(ARG_MUNICIPIO, municipio);
        b.putDouble(ARG_HECTARES, hectares);
        f.setArguments(b);
        return f;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle a = requireArguments();
        nomeMunicipio = a.getString(ARG_MUNICIPIO);
        hectares = a.getDouble(ARG_HECTARES);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_assistente, container, false);
        tvResumo = v.findViewById(R.id.text_resumo_previsao);
        tvStatus = v.findViewById(R.id.text_status_assistente);
        listaMensagens = v.findViewById(R.id.lista_mensagens);
        scroll = v.findViewById(R.id.scroll_mensagens);
        inputPergunta = v.findViewById(R.id.input_pergunta);
        btnEnviar = v.findViewById(R.id.button_enviar);
        sugestoes = v.findViewById(R.id.chips_sugestoes);

        v.findViewById(R.id.button_voltar).setOnClickListener(b -> getParentFragmentManager().popBackStack());
        btnEnviar.setOnClickListener(b -> enviar(inputPergunta.getText().toString()));
        inputPergunta.setOnEditorActionListener((t, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                enviar(inputPergunta.getText().toString());
                return true;
            }
            return false;
        });
        for (int id : new int[]{R.string.assistente_sugestao_1, R.string.assistente_sugestao_2,
                R.string.assistente_sugestao_3, R.string.assistente_sugestao_4}) {
            Chip chip = new Chip(requireContext());
            chip.setText(id);
            chip.setOnClickListener(c -> enviar(getString(id)));
            sugestoes.addView(chip);
        }

        // Ao abrir o teclado a área de mensagens encolhe: rola para a última mensagem
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t < ob - ot) scroll.post(this::rolarParaFim);
        });

        habilitarEntrada(false);
        tvStatus.setText(R.string.assistente_carregando);
        carregar();
        return v;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void carregar() {
        Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            try {
                PrevisaoRepository.Dados d = PrevisaoRepository.carregar(app);
                main.post(() -> {
                    if (!isAdded()) return;
                    dadosPrevisao = d;
                    previsao = d.buscar(nomeMunicipio);
                    if (previsao == null || !(hectares > 0)) {
                        tvStatus.setText(R.string.assistente_sem_previsao);
                        return;
                    }
                    calculo = CalculoSafra.calcular(previsao, hectares);
                    mostrarResumo();
                    carregarDadosUsuario();
                });
            } catch (Exception e) {
                Log.e("Assistente", "Erro ao ler previsão", e);
                main.post(() -> {
                    if (isAdded()) tvStatus.setText(R.string.previsao_erro_carregar);
                });
            }
        });
    }

    private void carregarDadosUsuario() {
        DadosUsuarioRepository.carregar(d -> {
            if (!isAdded()) return;
            prontoPara(d);
        }, e -> {
            Log.w("Assistente", "Sem dados do Firestore; seguindo só com a previsão", e);
            if (!isAdded()) return;
            prontoPara(new DadosSafraUsuario());
        });
    }

    private void prontoPara(DadosSafraUsuario d) {
        dadosUsuario = d;
        pseudonimos = new Pseudonimos(d.funcionarios);
        try {
            assistente = new AssistenteGemini();
        } catch (Exception e) {
            Log.e("Assistente", "Firebase AI Logic indisponível", e);
            tvStatus.setText(R.string.assistente_erro_config);
            return;
        }
        tvStatus.setText(R.string.assistente_aviso_privacidade);
        habilitarEntrada(true);
        if (listaMensagens.getChildCount() == 0) {
            adicionarMensagem(getString(R.string.assistente_boas_vindas, previsao.nome), false, null);
        }
    }

    private void mostrarResumo() {
        tvResumo.setText(getString(R.string.assistente_resumo,
                previsao.nome, decimal(calculo.hectares), dadosPrevisao.anoSafra,
                inteiro(calculo.sacasPrevistas), inteiro(calculo.sacasFaixaMin), inteiro(calculo.sacasFaixaMax),
                decimal(previsao.previstoScHa),
                getString(previsao.confiabilidadeBaixa ? R.string.assistente_conf_baixa : R.string.assistente_conf_normal)));
    }

    private void enviar(String textoPergunta) {
        String pergunta = textoPergunta == null ? "" : textoPergunta.trim();
        if (pergunta.isEmpty() || aguardando || assistente == null) return;

        inputPergunta.setText("");
        adicionarMensagem(pergunta, true, null);

        final JSONObject contexto;
        try {
            contexto = ContextoAssistente.montar(dadosPrevisao, previsao, calculo, dadosUsuario, pseudonimos);
        } catch (Exception e) {
            Log.e("Assistente", "Erro ao montar contexto", e);
            adicionarMensagem(getString(R.string.assistente_erro_resposta), false, null);
            return;
        }
        String perguntaAnonima = pseudonimos.anonimizar(pergunta);

        aguardando = true;
        habilitarEntrada(false);
        View digitando = adicionarMensagem(getString(R.string.assistente_digitando), false, null);

        assistente.perguntar(historico, contexto.toString(), perguntaAnonima, main::post,
                new AssistenteGemini.Callback() {
                    @Override
                    public void aoResponder(String resposta) {
                        if (!isAdded()) return;
                        listaMensagens.removeView(digitando);
                        historico.add(new AssistenteGemini.Troca(perguntaAnonima, resposta));
                        List<String> suspeitos = VerificadorNumeros.naoEncontrados(resposta, contexto);
                        String aviso = suspeitos.isEmpty() ? null
                                : getString(R.string.assistente_aviso_numeros, String.join(", ", suspeitos));
                        adicionarMensagem(pseudonimos.restaurar(resposta), false, aviso);
                        terminar();
                    }

                    @Override
                    public void aoFalhar(Throwable erro) {
                        Log.e("Assistente", "Erro do modelo", erro);
                        if (!isAdded()) return;
                        listaMensagens.removeView(digitando);
                        adicionarMensagem(getString(mensagemDeErro(erro)), false, null);
                        terminar();
                    }
                });
    }

    /** Traduz o erro do Firebase AI Logic em uma mensagem útil (nem todo erro é falta de internet). */
    private static int mensagemDeErro(Throwable erro) {
        Throwable e = erro;
        while (e != null) {
            String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if (msg.contains("app check")) return R.string.assistente_erro_app_check;
            if (msg.contains("credits") || msg.contains("billing") || msg.contains("prepay")) {
                return R.string.assistente_erro_creditos;
            }
            if (e instanceof ServiceDisabledException || e instanceof APINotConfiguredException
                    || e instanceof PermissionMissingException || e instanceof InvalidAPIKeyException
                    || msg.contains("permission denied") || msg.contains("api key")) {
                return R.string.assistente_erro_permissao;
            }
            if (e instanceof QuotaExceededException) return R.string.assistente_erro_cota;
            if (e instanceof PromptBlockedException || e instanceof ResponseStoppedException) {
                return R.string.assistente_erro_bloqueado;
            }
            if (e instanceof ServerException && (msg.contains("not found") || msg.contains("is not supported"))) {
                return R.string.assistente_erro_modelo;
            }
            if (e instanceof RequestTimeoutException || e instanceof java.io.IOException) {
                return R.string.assistente_erro_resposta;
            }
            e = e.getCause();
        }
        return R.string.assistente_erro_generico;
    }

    private void terminar() {
        aguardando = false;
        habilitarEntrada(true);
    }

    private void habilitarEntrada(boolean on) {
        inputPergunta.setEnabled(on);
        btnEnviar.setEnabled(on);
        for (int i = 0; i < sugestoes.getChildCount(); i++) sugestoes.getChildAt(i).setEnabled(on);
    }

    private View adicionarMensagem(String texto, boolean doUsuario, @Nullable String aviso) {
        View item = LayoutInflater.from(requireContext()).inflate(
                doUsuario ? R.layout.item_mensagem_usuario : R.layout.item_mensagem_assistente,
                listaMensagens, false);
        ((TextView) item.findViewById(R.id.text_mensagem)).setText(texto);
        TextView tvAviso = item.findViewById(R.id.text_aviso_mensagem);
        if (tvAviso != null) {
            if (aviso != null) {
                tvAviso.setText(aviso);
                tvAviso.setVisibility(View.VISIBLE);
                tvAviso.setTextColor(ContextCompat.getColor(requireContext(), R.color.error));
            } else {
                tvAviso.setVisibility(View.GONE);
            }
        }
        listaMensagens.addView(item);
        scroll.post(this::rolarParaFim);
        return item;
    }

    /** Rola até a última mensagem sem tirar o foco do campo de pergunta (fullScroll moveria o foco). */
    private void rolarParaFim() {
        if (scroll != null) scroll.smoothScrollTo(0, listaMensagens.getBottom());
    }

    private static String inteiro(double v) {
        return String.format(BR, "%,.0f", v);
    }

    private static String decimal(double v) {
        return String.format(BR, "%,.1f", v);
    }
}
