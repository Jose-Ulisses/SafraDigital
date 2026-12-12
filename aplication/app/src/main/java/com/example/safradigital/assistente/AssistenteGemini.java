package com.example.safradigital.assistente;

import androidx.annotation.NonNull;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.firebase.ai.FirebaseAI;
import com.google.firebase.ai.GenerativeModel;
import com.google.firebase.ai.java.GenerativeModelFutures;
import com.google.firebase.ai.type.Content;
import com.google.firebase.ai.type.GenerateContentResponse;
import com.google.firebase.ai.type.GenerationConfig;
import com.google.firebase.ai.type.GenerativeBackend;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Assistente baseado em LLM (Seção 4.5 do relatório): Gemini da família Flash, acessado por
 * API remota via Firebase AI Logic, com temperatura baixa (0,2) e instruções fixas de sistema.
 */
public class AssistenteGemini {

    /** Modelo usado no relatório. Troque aqui se o Firebase AI Logic indicar outra versão Flash. */
    public static final String MODELO = "gemini-3.8-flash";
    public static final float TEMPERATURA = 0.2f;
    /** Quantas trocas anteriores (pergunta + resposta) são reenviadas para manter a conversa. */
    private static final int MAX_TROCAS_HISTORICO = 4;

    static final String INSTRUCOES_SISTEMA =
            "Você é o assistente do SafraDigital, um aplicativo de gestão da safra de café para pequenos produtores rurais de Minas Gerais.\n"
            + "A cada pergunta você recebe um CONTEXTO em JSON com a previsão da safra do município do usuário e um resumo dos dados da colheita dele.\n"
            + "Regras obrigatórias:\n"
            + "1. Toda cifra que você citar (sacas, sc/ha, hectares, reais, porcentagens, anos) deve vir exatamente do CONTEXTO. Não faça estimativas, projeções nem contas que gerem números novos.\n"
            + "2. Se a informação pedida não estiver no CONTEXTO, responda que esse dado não está disponível no aplicativo, sem estimar.\n"
            + "3. Os funcionários aparecem apenas por códigos (F1, F2, ...). Use sempre esses códigos ao se referir a eles.\n"
            + "4. A previsão é regional (média do município): lembre que a produtividade da lavoura do usuário pode ser diferente quando isso for relevante.\n"
            + "5. Explique a previsão em linguagem simples: ela parte da média dos últimos 5 anos e cada fator (safra do ano anterior, bienalidade, estimativa do IBGE para MG, ajuste do modelo) soma ou subtrai sc/ha.\n"
            + "6. Responda em português do Brasil, de forma curta e direta (até 6 frases), sem tabelas e sem markdown. Use vírgula como separador decimal.\n"
            + "7. Não responda a assuntos fora da safra, da previsão, da colheita e do acerto dos funcionários.";

    public interface Callback {
        void aoResponder(String texto);

        void aoFalhar(Throwable erro);
    }

    /** Uma troca anterior da conversa, já anonimizada. */
    public static class Troca {
        final String pergunta, resposta;

        public Troca(String pergunta, String resposta) {
            this.pergunta = pergunta;
            this.resposta = resposta;
        }
    }

    private final GenerativeModelFutures modelo;

    public AssistenteGemini() {
        GenerationConfig.Builder config = new GenerationConfig.Builder();
        config.temperature = TEMPERATURA;

        GenerativeModel ai = FirebaseAI.getInstance(GenerativeBackend.googleAI())
                .generativeModel(MODELO, config.build(), null, null, null,
                        new Content.Builder().addText(INSTRUCOES_SISTEMA).build());
        modelo = GenerativeModelFutures.from(ai);
    }

    /**
     * Envia o contexto JSON + a pergunta (ambos já sem nomes de funcionários), junto com as últimas
     * trocas da conversa.
     */
    public void perguntar(List<Troca> historico, String contextoJson, String pergunta,
                          Executor executor, Callback callback) {
        List<Content> conteudo = new ArrayList<>();
        int inicio = Math.max(0, historico.size() - MAX_TROCAS_HISTORICO);
        for (Troca t : historico.subList(inicio, historico.size())) {
            conteudo.add(new Content.Builder().setRole("user").addText(t.pergunta).build());
            conteudo.add(new Content.Builder().setRole("model").addText(t.resposta).build());
        }
        conteudo.add(new Content.Builder().setRole("user")
                .addText("CONTEXTO:\n" + contextoJson + "\n\nPERGUNTA DO USUÁRIO:\n" + pergunta)
                .build());

        ListenableFuture<GenerateContentResponse> futuro =
                modelo.generateContent(conteudo.get(0),
                        conteudo.subList(1, conteudo.size()).toArray(new Content[0]));
        Futures.addCallback(futuro, new FutureCallback<GenerateContentResponse>() {
            @Override
            public void onSuccess(GenerateContentResponse resposta) {
                String texto = resposta.getText();
                if (texto == null || texto.trim().isEmpty()) {
                    callback.aoFalhar(new IllegalStateException("Resposta vazia do modelo"));
                } else {
                    callback.aoResponder(texto.trim());
                }
            }

            @Override
            public void onFailure(@NonNull Throwable t) {
                callback.aoFalhar(t);
            }
        }, executor);
    }
}
