package com.example.safradigital.predicao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Confere o arquivo de previsão do App e o cálculo por hectare com os valores do relatório (Seção 6.1). */
public class PrevisaoSafraTest {

    private static PrevisaoRepository.Dados dados;

    @BeforeClass
    public static void carregar() throws Exception {
        String json = new String(Files.readAllBytes(Paths.get("src/main/assets/previsao_safra.json")),
                StandardCharsets.UTF_8);
        dados = PrevisaoRepository.parse(new JSONObject(json));
    }

    @Test
    public void arquivoTemSafra2026ComEstimativaDeJaneiro() {
        assertEquals(2026, dados.anoSafra);
        assertEquals(474, dados.porNome.size());
        assertEquals(26.6, dados.estimativaMgScHa, 1e-9);
        assertEquals(24.2, dados.mediaMg5AnosScHa, 1e-9);
        assertEquals(9.8, dados.variacaoMgPct, 1e-9);
    }

    @Test
    public void novaResendeIgualAoRelatorio() {
        PrevisaoMunicipio p = dados.buscar("nova resende");
        assertNotNull(p);
        assertEquals(26.7, p.previstoScHa, 1e-9);
        assertEquals(20.7, p.faixaMinScHa, 1e-9);
        assertEquals(34.6, p.faixaMaxScHa, 1e-9);
        assertEquals(24.6, p.media5AnosScHa, 1e-9);
        assertFalse(p.confiabilidadeBaixa);
        assertEquals(4, p.contribuicoes.size());
        assertEquals(0.7, p.contribuicoes.get(0).scHa, 1e-9);   // safra anterior
        assertEquals(-0.4, p.contribuicoes.get(1).scHa, 1e-9);  // bienalidade
        assertEquals(2.1, p.contribuicoes.get(2).scHa, 1e-9);   // estimativa IBGE MG
        assertEquals(-0.2, p.contribuicoes.get(3).scHa, 1e-9);  // ajuste do modelo
    }

    @Test
    public void lavouraDe100HectaresEmNovaResende() {
        CalculoSafra c = CalculoSafra.calcular(dados.buscar("Nova Resende"), 100);
        assertEquals(2670, c.sacasPrevistas, 1e-6);
        assertEquals(2070, c.sacasFaixaMin, 1e-6);
        assertEquals(3460, c.sacasFaixaMax, 1e-6);
    }

    @Test
    public void buscaIgnoraAcentos() {
        PrevisaoMunicipio p = dados.buscar("sao sebastiao do paraiso");
        assertNotNull(p);
        assertEquals("São Sebastião do Paraíso", p.nome);
    }

    @Test
    public void lerHectaresAceitaVirgulaEPonto() {
        assertEquals(12.5, CalculoSafra.lerHectares("12,5"), 1e-9);
        assertEquals(12.5, CalculoSafra.lerHectares("12.5"), 1e-9);
        assertEquals(1250.5, CalculoSafra.lerHectares("1.250,5"), 1e-9);
        assertTrue(Double.isNaN(CalculoSafra.lerHectares("")));
        assertTrue(Double.isNaN(CalculoSafra.lerHectares("0")));
        assertTrue(Double.isNaN(CalculoSafra.lerHectares("abc")));
    }

    @Test(expected = IllegalArgumentException.class)
    public void areaZeroInvalida() {
        CalculoSafra.calcular(dados.buscar("Nova Resende"), 0);
    }
}
