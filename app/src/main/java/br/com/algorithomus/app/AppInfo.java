package br.com.algorithomus.app;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class AppInfo {
    final String id;
    final String name;
    final String icon;
    final String onlinePath;

    AppInfo(String id, String name, String icon, String onlinePath) {
        this.id = id;
        this.name = name;
        this.icon = icon;
        this.onlinePath = onlinePath;
    }

    // The original website root is the complete simulated phone. It owns the
    // lock screen, home pages, navigation, status, recents, notifications and
    // the nine original iframe-based mini-apps.
    static final AppInfo ROOT =
        new AppInfo("__algorithomus_root__", "Algorithomus", "icon.webp", "");

    static final List<AppInfo> PAGE_ONE = Collections.unmodifiableList(Arrays.asList(
        new AppInfo("calculadora", "Calculadora", "calculadora.webp", "apps/calculadora/?v=2"),
        new AppInfo("configuracoes", "Configurações", "configuracoes.webp", "apps/configuracoes/?v=10"),
        new AppInfo("mensagens", "Mensagens", "mensagens.webp", "apps/mensagens/?v=12"),
        new AppInfo("y", "Y", "twitter.webp", "apps/y/?v=5"),
        new AppInfo("galeria", "Galeria", "galeria.webp", "apps/galeria/?v=9"),
        new AppInfo("telefone", "Telefone", "telefone.webp", "apps/telefone/?v=2")
    ));

    static final List<AppInfo> PAGE_TWO = Collections.unmodifiableList(Arrays.asList(
        new AppInfo("tetris", "Frutris", "tetris.webp", "apps/tetris/?v=2"),
        new AppInfo("cobrinha", "Cobrinha", "cobrinha.webp", "apps/cobrinha/?v=2"),
        new AppInfo("sem-nome", "Diário Pessoal", "anotacoes.webp", "apps/sem-nome/?v=5")
    ));

    static AppInfo find(String id) {
        if (id == null || id.trim().isEmpty() || ROOT.id.equals(id)) return ROOT;
        for (AppInfo app : PAGE_ONE) if (app.id.equals(id)) return app;
        for (AppInfo app : PAGE_TWO) if (app.id.equals(id)) return app;
        return null;
    }
}