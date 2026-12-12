package com.example.safradigital.assistente;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.safradigital.predicao.CalculoSafra;
import com.example.safradigital.predicao.PrevisaoMunicipio;
import com.example.safradigital.predicao.PrevisaoRepository;
import com.example.safradigital.predicao.PrevisaoRepositoryTestAccess;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class AssistenteTest {

    private DadosSafraUsuario usuario;
    private Pseudonimos pseudonimos;
    private JSONObject contexto;

    @Before
    public void montar() throws Exception {
        usuario = new DadosSafraUsuario();
        usuario.lavouras.add(new DadosSafraUsuario.Lavoura("L1", "Sítio Boa Vista"));
        usuario.talhoes.add(new DadosSafraUsuario.Talhao("T1", "L1", "Talhão de Cima", 25));
        usuario.talhoes.add(new DadosSafraUsuario.Talhao("T2", "L1", "Talhão do Brejo", 30));
        usuario.funcionarios.add(new DadosSafraUsuario.Funcionario("A", "João Pedro"));
        usuario.funcionarios.add(new DadosSafraUsuario.Funcionario("B", "Maria"));
        usuario.colheitas.add(new DadosSafraUsuario.Colheita("L1", "T1", "A", 10));
        usuario.colheitas.add(new DadosSafraUsuario.Colheita("L1", "T2", "A", 4));
        usuario.colheitas.add(new DadosSafraUsuario.Colheita("L1", "T1", "B", 6));
        pseudonimos = new Pseudonimos(usuario.funcionarios);

        PrevisaoRepository.Dados dados = PrevisaoRepositoryTestAccess.carregarAsset();
        PrevisaoMunicipio p = dados.buscar("Nova Resende");
        contexto = ContextoAssistente.montar(dados, p, CalculoSafra.calcular(p, 100), usuario, pseudonimos);
    }

    @Test
    public void contextoTemPrevisaoDoRelatorio() throws Exception {
        JSONObject prev = contexto.getJSONObject("previsao");
        assertEquals(26.7, prev.getDouble("rendimento_previsto_sc_ha"), 1e-9);
        assertEquals(2670, prev.getLong("producao_prevista_sacas"));
        assertEquals(2070, prev.getJSONArray("faixa_80_sacas").getLong(0));
        assertEquals(3460, prev.getJSONArray("faixa_80_sacas").getLong(1));
        assertEquals("normal", prev.getString("confiabilidade"));
        assertEquals(4, prev.getJSONArray("contribuicoes_shapley").length());
    }

    @Test
    public void acertoIgualSomaQuantidadeVezesPreco() throws Exception {
        JSONObject u = contexto.getJSONObject("dados_do_usuario");
        assertEquals(20, u.getDouble("total_sacas_colhidas"), 1e-9);
        // F1: 10*25 + 4*30 = 370 ; F2: 6*25 = 150
        assertEquals(370, u.getJSONArray("funcionarios").getJSONObject(0).getDouble("acerto_total_reais"), 1e-9);
        assertEquals(150, u.getJSONArray("funcionarios").getJSONObject(1).getDouble("acerto_total_reais"), 1e-9);
        assertEquals(520, u.getDouble("total_acerto_reais"), 1e-9);
        assertEquals(16, u.getJSONArray("lavouras").getJSONObject(0)
                .getJSONArray("talhoes").getJSONObject(0).getDouble("sacas_colhidas"), 1e-9);
    }

    @Test
    public void contextoNaoTemNomesDosFuncionarios() {
        String json = contexto.toString();
        assertFalse(json.contains("João"));
        assertFalse(json.contains("Maria"));
        assertTrue(json.contains("\"F1\""));
    }

    @Test
    public void pseudonimosIdaEVolta() {
        assertEquals("Quanto devo ao F1 e à F2?", pseudonimos.anonimizar("Quanto devo ao joao pedro e à MARIA?"));
        assertEquals("Mariana colheu", pseudonimos.anonimizar("Mariana colheu"));
        assertEquals("João Pedro deve receber R$ 370,00.", pseudonimos.restaurar("F1 deve receber R$ 370,00."));
    }

    @Test
    public void verificadorAceitaNumerosDoContexto() {
        String ok = "A previsão é de 2.670 sacas (26,7 sc/ha), com faixa de 80% entre 2.070 e 3.460 sacas. "
                + "A estimativa do IBGE somou 2,1 sc/ha e a bienalidade tirou 0,4. Em 2025 foram 27,0 sc/ha. "
                + "O F1 deve receber R$ 370,00 e o total é R$ 520.";
        assertTrue(VerificadorNumeros.naoEncontrados(ok, contexto).isEmpty());
    }

    @Test
    public void verificadorApontaNumeroInventado() {
        List<String> r = VerificadorNumeros.naoEncontrados("Você deve colher cerca de 3.000 sacas, ou 31,5 sc/ha.", contexto);
        assertEquals(Arrays.asList("3.000", "31,5"), r);
    }
}
