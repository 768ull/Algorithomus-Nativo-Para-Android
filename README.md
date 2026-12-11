# Algorithomus para Android — reconstrução fiel

## O que mudou nesta revisão

O APK 0.1.0 era um protótipo descartável de navegação: desenhava uma home genérica e deixava o sistema original sem uso. O novo ponto de entrada encaminha o Android para a página raiz original `assets/site/index.html`.

A página raiz original contém o simulador completo: inicialização, aparelho, tela bloqueada, emergência, duas páginas da home, status, notificações, recentes, navegação, efeitos e os nove mini-apps originais. O HTML, CSS, JavaScript, persistência e os arquivos de mídia continuam sendo copiados da release sem substituição por telas simplificadas.

O app usa o endereço oficial `https://algorithomus.com.br/` como origem tanto online quanto no fallback local. Quando a rede validada cai, recursos estáticos do mesmo domínio são servidos pelo `WebViewAssetLoader`; ao reconectar, novas requisições podem voltar ao servidor sem reiniciar a tela atual.

## Limite técnico que não será escondido

Esta versão 0.2.0 é uma **base de compatibilidade fiel ao runtime original**, não a conversão nativa final do shell. A raiz original ainda executa em WebView para não perder a lógica existente. A migração das telas do sistema para Views/Activities nativas e a substituição gradual dos controles simulados por APIs Android reais continuam pendentes.

Não foi excluído nenhum arquivo do código original. O build compara a contagem de arquivos `assets/site` no APK com a contagem extraída do pacote original e verifica a entrada raiz, módulos centrais e os nove apps.

## Próximas etapas da conversão nativa

1. Criar inventário funcional por módulo JavaScript e estado compartilhado.
2. Implementar a tela de bloqueio e o padrão triangular em Activity/View nativa sem alterar a implementação original de referência.
3. Migrar home, widgets, status e navegação, mantendo o comportamento original e as rotas dos nove mini-apps.
4. Implementar integrações permitidas com Android 10+: rede, bateria, volume, vibração, discador, painel de Wi-Fi/Bluetooth e permissões reais.
5. Migrar notificações e recentes respeitando as restrições de um aplicativo normal.
6. Reconciliar os 196 recursos do espelho que retornaram HTTP 404 e validar áudios/vídeos do Diário Pessoal.
7. Testar cada tela das 28 páginas de referência e cada mini-app em Android 10 e no telefone físico.

## Compatibilidade

- `minSdk = 29` (Android 10).
- Package de teste isolado: `br.com.algorithomus.nativo.test`.
- Não contém uma ROM Android/GSI. Usa o Android instalado no dispositivo.
- O teste automatizado confirma que a página original é carregada e que o botão Voltar é encaminhado ao roteador original; não substitui validação em dispositivo físico.
