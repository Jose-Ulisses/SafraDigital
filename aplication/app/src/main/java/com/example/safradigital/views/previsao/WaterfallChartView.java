package com.example.safradigital.views.previsao;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.safradigital.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gráfico em cascata (waterfall): parte da média dos últimos 5 anos, mostra quanto cada fator
 * somou ou subtraiu (valores de Shapley) e termina na previsão. Igual à Figura 1 do relatório.
 */
public class WaterfallChartView extends View {

    public static final class Barra {
        final String rotulo;
        final double valor;
        final boolean total;

        private Barra(String rotulo, double valor, boolean total) {
            this.rotulo = rotulo;
            this.valor = valor;
            this.total = total;
        }

        public static Barra total(String rotulo, double valor) {
            return new Barra(rotulo, valor, true);
        }

        public static Barra variacao(String rotulo, double valor) {
            return new Barra(rotulo, valor, false);
        }
    }

    private final List<Barra> barras = new ArrayList<>();
    private final Paint pBarra = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTexto = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRotulo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLinha = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int corTotal, corPositivo, corNegativo;
    private final float dp;

    public WaterfallChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        corTotal = ContextCompat.getColor(context, R.color.chartTotal);
        corPositivo = ContextCompat.getColor(context, R.color.chartPositivo);
        corNegativo = ContextCompat.getColor(context, R.color.chartNegativo);

        pTexto.setColor(ContextCompat.getColor(context, R.color.onSurface));
        pTexto.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        pTexto.setTextAlign(Paint.Align.CENTER);
        pTexto.setFakeBoldText(true);

        pRotulo.setColor(ContextCompat.getColor(context, R.color.onSurfaceVariant));
        pRotulo.setTextSize(10 * getResources().getDisplayMetrics().scaledDensity);
        pRotulo.setTextAlign(Paint.Align.CENTER);

        pLinha.setColor(ContextCompat.getColor(context, R.color.outline));
        pLinha.setStrokeWidth(dp);
    }

    public void setBarras(List<Barra> novas) {
        barras.clear();
        barras.addAll(novas);
        StringBuilder desc = new StringBuilder();
        for (Barra b : novas) {
            desc.append(b.rotulo).append(": ").append(formatar(b.valor, !b.total)).append(". ");
        }
        setContentDescription(desc.toString());
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (barras.isEmpty()) return;

        // Extremos da escada para definir a escala do eixo
        double acumulado = 0, min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (Barra b : barras) {
            double inicio = b.total ? 0 : acumulado;
            double fim = b.total ? b.valor : acumulado + b.valor;
            if (!b.total) {
                min = Math.min(min, Math.min(inicio, fim));
                max = Math.max(max, Math.max(inicio, fim));
            } else {
                min = Math.min(min, fim);
                max = Math.max(max, fim);
            }
            acumulado = fim;
        }
        // Eixo não começa em zero (como na Figura 1) para os fatores ficarem visíveis
        double faixa = Math.max(max - min, Math.abs(max) * 0.05 + 1e-9);
        double base = Math.max(0, min - faixa * 0.6);
        double topo = max + faixa * 0.25;

        float rotuloAltura = pRotulo.getTextSize() * 2.6f;
        float valorAltura = pTexto.getTextSize() * 1.6f;
        float areaTopo = getPaddingTop() + valorAltura;
        float areaBase = getHeight() - getPaddingBottom() - rotuloAltura;
        float largura = getWidth() - getPaddingLeft() - getPaddingRight();
        float slot = largura / barras.size();
        float larguraBarra = slot * 0.62f;

        canvas.drawLine(getPaddingLeft(), areaBase, getWidth() - getPaddingRight(), areaBase, pLinha);

        acumulado = 0;
        float xAnteriorFim = -1, yAnterior = 0;
        for (int i = 0; i < barras.size(); i++) {
            Barra b = barras.get(i);
            double inicio = b.total ? base : acumulado;
            double fim = b.total ? b.valor : acumulado + b.valor;

            float cx = getPaddingLeft() + slot * i + slot / 2f;
            float y1 = mapear(inicio, base, topo, areaTopo, areaBase);
            float y2 = mapear(fim, base, topo, areaTopo, areaBase);
            float top = Math.min(y1, y2), bottom = Math.max(y1, y2);
            if (bottom - top < 2 * dp) bottom = top + 2 * dp;

            pBarra.setColor(b.total ? corTotal : (b.valor >= 0 ? corPositivo : corNegativo));
            rect.set(cx - larguraBarra / 2f, top, cx + larguraBarra / 2f, bottom);
            canvas.drawRoundRect(rect, 3 * dp, 3 * dp, pBarra);

            // Linha conectando o fim de uma barra ao início da próxima
            if (xAnteriorFim >= 0) {
                canvas.drawLine(xAnteriorFim, yAnterior, rect.left, yAnterior, pLinha);
            }
            xAnteriorFim = rect.right;
            yAnterior = y2;

            canvas.drawText(formatar(b.valor, !b.total), cx, top - pTexto.getTextSize() * 0.4f, pTexto);
            desenharRotulo(canvas, b.rotulo, cx, areaBase + pRotulo.getTextSize() * 1.2f, slot * 0.98f);

            acumulado = fim;
        }
    }

    private static float mapear(double v, double base, double topo, float yTopo, float yBase) {
        double t = (v - base) / (topo - base);
        return (float) (yBase - t * (yBase - yTopo));
    }

    /** Quebra o rótulo em até duas linhas para caber sob a barra. */
    private void desenharRotulo(Canvas c, String texto, float cx, float y, float maxLargura) {
        String[] palavras = texto.split(" ");
        StringBuilder l1 = new StringBuilder(), l2 = new StringBuilder();
        for (String p : palavras) {
            String teste = l1.length() == 0 ? p : l1 + " " + p;
            if (l2.length() == 0 && pRotulo.measureText(teste) <= maxLargura) {
                l1.setLength(0);
                l1.append(teste);
            } else {
                if (l2.length() > 0) l2.append(' ');
                l2.append(p);
            }
        }
        c.drawText(l1.toString(), cx, y, pRotulo);
        if (l2.length() > 0) {
            c.drawText(reticencias(l2.toString(), maxLargura), cx, y + pRotulo.getTextSize() * 1.2f, pRotulo);
        }
    }

    private String reticencias(String s, float max) {
        if (pRotulo.measureText(s) <= max) return s;
        while (s.length() > 1 && pRotulo.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static String formatar(double v, boolean comSinal) {
        Locale br = Locale.forLanguageTag("pt-BR");
        String s = String.format(br, "%,.1f", Math.abs(v));
        if (!comSinal) return v < 0 ? "−" + s : s;
        return (v < 0 ? "−" : "+") + s;
    }
}
