#!/usr/bin/env python3
"""Previsão do rendimento de café (sacas/ha) por município de Minas Gerais para o App SafraDigital.

Modelo: regressão Ridge treinada em painel (municípios x anos), prevendo o desvio do rendimento
em relação à média dos 5 anos anteriores do próprio município:

    ln(previsto / media5) = intercepto
                          + c1 * ln(safra_anterior / media5)        (safra do ano anterior)
                          + c2 * ln(safra_2_anos / media5)          (bienalidade)
                          + c3 * ln(estimativa_MG / media5_MG)      (IBGE/LSPA para Minas Gerais)

As contribuições de cada fator (IA explicável) são valores de Shapley exatos, em sacas/ha,
partindo da média de 5 anos do município. A faixa de 80% vem do erro do modelo nos anos anteriores.

Dados de entrada:
  --pam   CSV da Tabela 1613 do SIDRA (municípios de MG, café em grão total, com códigos dos municípios),
          contendo as variáveis "Área colhida" e "Rendimento médio da produção".
  --lspa  XLSX da Tabela 6588 do SIDRA (Minas Gerais, café arábica, série mensal), aba "Rendimento médio".

Uso:
  python prever_safra.py --pam tabelaCompleta.csv --lspa estimativaSafraMinasGerais.xlsx
  python prever_safra.py --pam ... --lspa ... --ano 2027 --mes 1 --municipio 3145109
"""
import argparse
import csv
import datetime
import itertools
import json
import math
import re

import numpy as np
import openpyxl
import pandas as pd
from sklearn.linear_model import RidgeCV

SACA_KG = 60.0
AREA_MIN_TREINO_HA = 200      # municípios menores têm dados muito ruidosos para treinar
Z_80 = 1.2816                 # quantil normal para a faixa de 80%
ANOS_BACKTEST = 7
MESES = {'janeiro': 1, 'fevereiro': 2, 'março': 3, 'abril': 4, 'maio': 5, 'junho': 6, 'julho': 7,
         'agosto': 8, 'setembro': 9, 'outubro': 10, 'novembro': 11, 'dezembro': 12}
NOME_MES = {v: k for k, v in MESES.items()}
FATORES = {  # coluna do modelo -> nome exibido no App
    'an_R1': 'Safra do ano anterior',
    'an_R2': 'Bienalidade (safra de 2 anos atrás)',
    'mg': 'Estimativa do IBGE para Minas Gerais',
}


# ----------------------------------------------------------------------------- leitura dos dados
def _numero(v):
    v = str(v).strip()
    if re.fullmatch(r'\d+(\.\d+)?', v):
        return float(v)
    return 0.0 if v == '-' else np.nan          # "-" = zero absoluto; "...", "..", "X" = sem dado


def ler_pam(caminho):
    """CSV do SIDRA (Tabela 1613), com um bloco por variável. Retorna município x ano."""
    linhas = list(csv.reader(open(caminho, encoding='utf-8-sig', newline=''), delimiter=';'))
    registros, variavel, anos = [], None, None
    for r in linhas:
        if not r:
            continue
        if r[0].startswith('Variável - '):
            nome = r[0].lower()
            variavel = ('area_colh' if 'colhida' in nome else
                        'rend' if 'rendimento' in nome else
                        'prod_t' if 'quantidade' in nome else None)
            continue
        if r[0] == 'Cód.' and len(r) > 2 and r[2].isdigit():
            anos = [int(a) for a in r[2:]]
            continue
        if variavel and anos and r[0].isdigit():
            nome_mun = re.sub(r'\s*\(MG\)$', '', r[1])
            registros += [(int(r[0]), nome_mun, variavel, a, _numero(v)) for a, v in zip(anos, r[2:])]
    if not registros:
        raise ValueError(f'Nenhum dado reconhecido em {caminho}. Exporte a Tabela 1613 em CSV com os códigos dos municípios.')
    df = pd.DataFrame(registros, columns=['codigo_ibge', 'municipio', 'var', 'ano', 'valor'])
    df = df.pivot_table(index=['codigo_ibge', 'municipio', 'ano'], columns='var', values='valor').reset_index()
    for col in ('area_colh', 'rend'):
        if col not in df:
            raise ValueError(f'A variável "{col}" não foi encontrada no arquivo da PAM.')
    return df


def ler_lspa(caminho):
    """XLSX do SIDRA (Tabela 6588), aba de rendimento médio do café arábica de MG. Retorna ano x mês (kg/ha)."""
    for ws in openpyxl.load_workbook(caminho, data_only=True):
        r = list(ws.iter_rows(values_only=True))
        if len(r) > 6 and 'rendimento' in str(r[1][0]).lower():
            serie = {}
            for j, periodo in enumerate(r[4]):
                if periodo is None or j + 1 >= len(r[5]):
                    continue
                nome_mes, ano = str(periodo).split()
                if 'rábica' in str(r[5][j + 1]):
                    serie[(int(ano), MESES[nome_mes])] = _numero(r[6][j + 1])
            return pd.Series(serie).unstack(1)
    raise ValueError(f'Aba de rendimento médio não encontrada em {caminho}.')


# ----------------------------------------------------------------------------- variáveis do modelo
def montar_painel(pam, lspa, mes):
    p = pam.sort_values(['codigo_ibge', 'ano']).copy()
    p['y'] = np.where((p.area_colh > 0) & (p.rend > 0), p.rend / SACA_KG, np.nan)
    g = p.groupby('codigo_ibge')
    p['R1'] = g.y.shift(1)
    p['R2'] = g.y.shift(2)
    p['M5'] = g.y.transform(lambda s: s.shift(1).rolling(5, min_periods=4).mean())
    p['A1'] = g.area_colh.shift(1)
    p['repetido'] = p.y == p.R1               # valor copiado do ano anterior pelo IBGE
    p['an_R1'] = np.log(p.R1 / p.M5)
    p['an_R2'] = np.log(p.R2 / p.M5)
    p['mg'] = p.ano.map(sinal_mg(lspa, mes))
    p['alvo'] = np.log(p.y / p.M5)
    return p


def sinal_mg(lspa, mes):
    """ln(estimativa do mês `mes` do ano / média das estimativas finais (dezembro) dos 5 anos anteriores)."""
    finais = lspa[12]
    sinal = {}
    for ano in lspa.index:
        anteriores = finais.loc[ano - 5:ano - 1].dropna()
        est = lspa.loc[ano].get(mes, np.nan)
        if len(anteriores) == 5 and not math.isnan(est):
            sinal[ano] = math.log(est / anteriores.mean())
    return sinal


def linhas_treino(p, ate_ano):
    return p[(p.ano < ate_ano) & (p.A1 >= AREA_MIN_TREINO_HA) & ~p.repetido
             & p[['alvo', *FATORES]].notna().all(axis=1)]


def treinar(treino):
    X = treino[list(FATORES)]
    media, desvio = X.mean(), X.std().replace(0, 1)
    ridge = RidgeCV(alphas=np.logspace(-1, 4, 40)).fit((X - media) / desvio, treino.alvo)
    coef = ridge.coef_ / desvio.values
    intercepto = float(ridge.intercept_ - (coef * media.values).sum())
    return intercepto, dict(zip(FATORES, map(float, coef)))


def prever_log(intercepto, coef, linhas):
    return intercepto + sum(coef[f] * linhas[f] for f in FATORES)


def calibrar_incerteza(p, ano_alvo):
    """Erro do modelo nos últimos anos (treinando só com o passado) -> sigma da faixa e erro médio."""
    erros_log, erros_pct = [], []
    for ano in range(ano_alvo - ANOS_BACKTEST, ano_alvo):
        treino = linhas_treino(p, ano)
        teste = p[(p.ano == ano) & (p.A1 >= AREA_MIN_TREINO_HA) & p[['y', 'M5', *FATORES]].notna().all(axis=1)]
        if treino.ano.nunique() < 2 or teste.empty:
            continue
        b0, c = treinar(treino)
        prev = teste.M5 * np.exp(prever_log(b0, c, teste))
        erros_log += list(np.log(teste.y / prev))
        erros_pct += list(np.abs(prev - teste.y) / teste.y * 100)
    return float(np.std(erros_log, ddof=1)), float(np.mean(erros_pct))


def contribuicoes_shapley(media5, termos):
    """Valores de Shapley exatos dos fatores (em sc/ha) para previsto = media5 * exp(soma dos termos)."""
    nomes = list(termos)
    valor = lambda conj: media5 * math.exp(sum(termos[n] for n in conj)) - media5
    shap = dict.fromkeys(nomes, 0.0)
    perms = list(itertools.permutations(nomes))
    for ordem in perms:
        acumulado = []
        for n in ordem:
            shap[n] += (valor(acumulado + [n]) - valor(acumulado)) / len(perms)
            acumulado.append(n)
    return shap


# ----------------------------------------------------------------------------- execução
def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--pam', default='tabelaCompleta.csv')
    ap.add_argument('--lspa', default='estimativaSafraMinasGerais.xlsx')
    ap.add_argument('--ano', type=int, help='ano da safra a prever (padrão: último ano da PAM + 1)')
    ap.add_argument('--mes', type=int, help='mês da estimativa do LSPA (padrão: o mais recente do ano alvo)')
    ap.add_argument('--saida', help='arquivo JSON de saída (padrão: previsao_safra_<ano>.json)')
    ap.add_argument('--municipio', type=int, help='código IBGE para mostrar na tela após gerar o arquivo')
    a = ap.parse_args()

    pam, lspa = ler_pam(a.pam), ler_lspa(a.lspa)
    ano = a.ano or int(pam.ano.max()) + 1
    if ano not in lspa.index or lspa.loc[ano].dropna().empty:
        raise SystemExit(f'O arquivo do LSPA não tem estimativa para {ano}.')
    mes = a.mes or int(lspa.loc[ano].dropna().index.max())

    # linha do ano alvo para cada município (y desconhecido)
    pam_alvo = pam[pam.ano == pam.ano.max()][['codigo_ibge', 'municipio']].assign(ano=ano, area_colh=np.nan, rend=np.nan)
    p = montar_painel(pd.concat([pam, pam_alvo], ignore_index=True), lspa, mes)

    b0, coef = treinar(linhas_treino(p, ano))
    sigma, erro_medio = calibrar_incerteza(p, ano)
    treino = linhas_treino(p, ano)

    alvo = p[(p.ano == ano) & p[['M5', 'R1', 'R2', 'mg']].notna().all(axis=1) & (p.A1 > 0)].copy()
    alvo['previsto'] = alvo.M5 * np.exp(prever_log(b0, coef, alvo))

    finais_mg = lspa[12].loc[ano - 5:ano - 1]
    municipios = {}
    for r in alvo.itertuples():
        termos = {'ajuste_modelo': b0, **{f: coef[f] * getattr(r, f) for f in FATORES}}
        shap = contribuicoes_shapley(r.M5, termos)
        hist = p[(p.codigo_ibge == r.codigo_ibge) & (p.ano < ano) & (p.ano >= ano - 10) & p.y.notna()]
        repetidos = int(p[(p.codigo_ibge == r.codigo_ibge) & p.ano.between(ano - 5, ano - 1)].repetido.sum())
        municipios[str(r.codigo_ibge)] = {
            'nome': r.municipio,
            'previsto_sc_ha': round(r.previsto, 1),
            'faixa_80_sc_ha': [round(r.previsto * math.exp(-Z_80 * sigma), 1), round(r.previsto * math.exp(Z_80 * sigma), 1)],
            'media_5_anos_sc_ha': round(r.M5, 1),
            'safra_anterior_sc_ha': round(r.R1, 1),
            'safra_2_anos_sc_ha': round(r.R2, 1),
            'area_colhida_ano_anterior_ha': round(r.A1),
            'contribuicoes_sc_ha': [   # base (media_5_anos_sc_ha) + soma das contribuições = previsto
                *({'fator': FATORES[f], 'sc_ha': round(shap[f], 1)} for f in FATORES),
                {'fator': 'Ajuste do modelo', 'sc_ha': round(shap['ajuste_modelo'], 1)},
            ],
            'confiabilidade': 'baixa' if (r.A1 < AREA_MIN_TREINO_HA or repetidos >= 3) else 'normal',
            'historico_sc_ha': {str(int(h.ano)): round(h.y, 1) for h in hist.itertuples()},
        }

    est_mg = float(lspa.loc[ano, mes])
    saida = {
        'versao': 2,
        'gerado_em': datetime.date.today().isoformat(),
        'ano_safra': ano,
        'unidade': 'sacas de 60 kg por hectare (sc/ha)',
        'fontes': {
            'municipios': 'IBGE - Produção Agrícola Municipal, Tabela 1613 (café em grão)',
            'estado': f'IBGE - LSPA, Tabela 6588 (café arábica, Minas Gerais), estimativa de {NOME_MES[mes]}/{ano}',
        },
        'estimativa_mg': {
            'mes_referencia': f'{NOME_MES[mes]}/{ano}',
            'rendimento_estimado_sc_ha': round(est_mg / SACA_KG, 1),
            'media_5_anos_sc_ha': round(finais_mg.mean() / SACA_KG, 1),
            'variacao_pct': round((math.exp(sinal_mg(lspa, mes)[ano]) - 1) * 100, 1),
        },
        'modelo': {
            'tipo': 'Ridge (regressão linear regularizada) em painel de municípios',
            'formula': 'previsto = media5 * exp(intercepto + c_safra_anterior*ln(R1/media5) '
                       '+ c_bienalidade*ln(R2/media5) + c_estimativa_mg*ln(estMG/media5MG))',
            'intercepto': round(b0, 5),
            'coeficientes': {'safra_anterior': round(coef['an_R1'], 5),
                             'bienalidade': round(coef['an_R2'], 5),
                             'estimativa_mg': round(coef['mg'], 5)},
            'valor_estimativa_mg': round(float(alvo.mg.iloc[0]), 5),
            'sigma_log': round(sigma, 4),
            'z_faixa_80': Z_80,
            'erro_medio_esperado_pct': round(erro_medio, 1),
            'anos_treino': [int(treino.ano.min()), int(treino.ano.max())],
            'observacoes_treino': int(len(treino)),
        },
        'avisos': [
            'Previsão regional: a produtividade da sua lavoura pode ser diferente da média do município.',
            f'Os dados do IBGE de {ano - 1} são preliminares e podem ser revisados.',
        ],
        'municipios': municipios,
    }
    arquivo = a.saida or f'previsao_safra_{ano}.json'
    with open(arquivo, 'w', encoding='utf-8') as f:
        json.dump(saida, f, ensure_ascii=False, indent=1)

    print(f'Arquivo para o App: {arquivo}')
    print(f'Safra {ano} | {len(municipios)} municípios | estimativa de MG: {NOME_MES[mes]}/{ano} '
          f'({saida["estimativa_mg"]["variacao_pct"]:+.1f}% sobre a média de 5 anos)')
    print(f'Faixa de 80%: previsto x {math.exp(-Z_80 * sigma):.2f} a x {math.exp(Z_80 * sigma):.2f} | '
          f'erro médio esperado: {erro_medio:.1f}%')
    if a.municipio:
        m = municipios.get(str(a.municipio))
        if m is None:
            print(f'Município {a.municipio} sem dados suficientes para a previsão.')
        else:
            print(f'\n{m["nome"]}: {m["previsto_sc_ha"]} sc/ha (faixa 80%: {m["faixa_80_sc_ha"][0]} a {m["faixa_80_sc_ha"][1]})')
            print(f'  {"Média dos últimos 5 anos":<40} {m["media_5_anos_sc_ha"]:.1f}')
            for c in m['contribuicoes_sc_ha']:
                print(f'  {c["fator"]:<40} {c["sc_ha"]:+.1f}')


if __name__ == '__main__':
    main()
