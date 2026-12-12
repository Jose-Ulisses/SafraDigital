# SafraDigital
Aplicativo móvel em desenvolvimento para auxiliar produtores rurais no gerenciamento da safra de café, permitindo o controle de lavouras, talhões, colheitas, cálculo automático do acerto de trabalhadores
e um modelo de predição para a próxima colheita.

Este aplicativo tem como objetivo substituir processos manuais utilizados no controle da produção de café por uma solução digital simples, eficiente e acessível diretamente no campo.
A aplicação permite registrar e consultar informações da colheita, além de futuramente oferecer previsões de produção com base em dados históricos.

# Como Executar
* Clone o repositório;
* Abra o projeto no Android Studio;
* Execute em um emulador ou dispositivo físico

# Predição da safra
A aba **Previsão** do App estima a produção da lavoura: o usuário escolhe o município (MG) e informa a área em hectares.
O App usa a previsão regional do modelo Ridge (sc/ha) e mostra o total em sacas, a faixa de 80%, o indicador de confiabilidade
e a contribuição de cada fator (valores de Shapley).

As previsões ficam em `aplication/app/src/main/assets/previsao_safra.json`, gerado a cada safra por `Predicition/prever_safra.py`
a partir dos dados do IBGE (PAM – Tabela 1613 e LSPA – Tabela 6588):

```
cd Predicition
python prever_safra.py --pam tabelaCompleta.csv --lspa estimativaSafraMinasGerais.xlsx --mes 1 --saida previsao_safra.json
```

Depois, copie o arquivo gerado para `aplication/app/src/main/assets/previsao_safra.json`.

# Assistente com LLM
Na tela de Previsão, o botão **Tirar dúvidas com o assistente** abre um chat que responde sobre a previsão e sobre os
dados da safra do usuário (colheita por talhão e por funcionário, valores do acerto). O modelo é o Gemini (família Flash),
acessado pelo **Firebase AI Logic** com temperatura 0,2 (`assistente/AssistenteGemini.java`).

A cada pergunta o App monta um contexto em JSON (`assistente/ContextoAssistente.java`) com a previsão, a faixa de 80%,
a confiabilidade, as contribuições de Shapley, o histórico do município e o resumo dos dados do usuário. Os funcionários
são enviados apenas como códigos (F1, F2, ...); o App troca nomes por códigos na pergunta e códigos por nomes na resposta.
Contra alucinações: as instruções de sistema exigem que toda cifra venha do contexto, o App confere os números da resposta
(`assistente/VerificadorNumeros.java`) e avisa se algum não consta nos dados, e os números oficiais ficam fixos no topo da tela.

Para funcionar, ative o Firebase AI Logic (Gemini Developer API) no console do Firebase do projeto.
O nome do modelo fica na constante `AssistenteGemini.MODELO`.
