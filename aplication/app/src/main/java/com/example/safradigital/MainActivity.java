package com.example.safradigital;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import android.view.View;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import com.example.safradigital.views.colheitas.ColheitaFragment;
import com.example.safradigital.views.funcionarios.FuncionariosFragment;
import com.example.safradigital.views.lavouras.LavourasFragment;
import com.example.safradigital.views.previsao.PrevisaoFragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Desenha atrás das barras do sistema em todas as versões (já é o padrão no Android 15+),
        // para o teclado ser tratado por insets de forma igual em todos os aparelhos.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        BottomNavigationView bottomNav = findViewById(R.id.bottom_navigation);

        // Teclado: o conteúdo termina onde o teclado começa e a barra inferior some enquanto se digita.
        // (Tratado só aqui, para nenhuma tela somar o espaço do teclado duas vezes.)
        View raiz = findViewById(R.id.main_root);
        ViewCompat.setOnApplyWindowInsetsListener(raiz, (v, insets) -> {
            boolean tecladoAberto = insets.isVisible(WindowInsetsCompat.Type.ime());
            int teclado = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            bottomNav.setVisibility(tecladoAberto ? View.GONE : View.VISIBLE);
            v.setPadding(0, 0, 0, tecladoAberto ? teclado : 0);
            return insets;
        });

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container, new ColheitaFragment())
                    .commit();
        }

        bottomNav.setOnItemSelectedListener(item -> {
            Fragment selectedFragment = null;
            int itemId = item.getItemId();
            
            if (itemId == R.id.navigation_colheita) {
                selectedFragment = new ColheitaFragment();
            } else if (itemId == R.id.navigation_lavoura) {
                selectedFragment = new LavourasFragment();
            } else if (itemId == R.id.navigation_funcionarios) {
                selectedFragment = new FuncionariosFragment();
            } else if (itemId == R.id.navigation_previsao) {
                selectedFragment = new PrevisaoFragment();
            }

            if (selectedFragment != null) {
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, selectedFragment)
                        .commit();
                return true;
            }
            return false;
        });
    }
}