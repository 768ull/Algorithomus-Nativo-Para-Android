# Algorithomus Nativo para Android

## Estado real do projeto

O APK 0.1.0 publicado é somente um protótipo técnico, não o porte completo descrito no PDF de referência. Ele tem uma tela inicial simplificada e abre nove aplicativos Web em uma Activity separada. Ainda não implementa a tela de bloqueio com padrão, emergência, painel de notificações, recentes, configurações completas, integração fiel com serviços de sistema, nem a navegação completa mostrada nas 28 capturas de referência.

A implementação futura deve seguir a referência funcional das 28 páginas em docs/REFERENCIA-FUNCIONAL-DO-PDF.md.

## Arquitetura pretendida

- Shell do telefone em Activities e Views Android nativas.
- Serviços do próprio Android para estado da rede, Wi-Fi, Bluetooth, bateria, volume e tela, respeitando as permissões e limitações de um aplicativo normal.
- WebView somente dentro de aplicativos que realmente são WebApps.
- Reaproveitar todos os códigos, recursos, estados, persistência e lógica originais do Algorithomus, sem substituir os aplicativos por atalhos vazios.
- Manter o servidor oficial como origem online e preservar fallback local sem eliminar recursos de mídia.
- Não embutir uma imagem GSI/ROM dentro do APK. Uma GSI é um sistema operacional para dispositivo/partição compatível, não uma dependência de aplicativo.

## Validação

O CI agora compila o APK e executa um teste em Android virtual que abre a Calculadora em WebAppActivity, verifica que o processo continua vivo e retorna ao shell nativo. Capturas e logcat do emulador ficam no artifact do workflow.

Esse smoke test valida a causa relatada de fechamento ao entrar em um WebApp; ele não declara concluídas as 28 telas do PDF nem substitui o teste físico no telefone.
