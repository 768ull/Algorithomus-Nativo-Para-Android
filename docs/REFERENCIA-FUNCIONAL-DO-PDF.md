# Referência funcional do Algorithomus Nativo

Este documento foi montado a partir do PDF de 28 páginas enviado pelo usuário em 10/12/2026. O PDF contém capturas de tela (não texto pesquisável); a referência correta são as imagens das páginas.

## Regra de arquitetura

- O shell do telefone (tela de bloqueio, desbloqueio, tela inicial, painel de notificações, recentes, status, navegação e configurações do aparelho) deve ser implementado com componentes Android nativos.
- Os nove aplicativos não devem ser convertidos todos em uma página Web. Cada aplicativo só usa WebView quando sua implementação original realmente é Web.
- Wi-Fi, Bluetooth, volume, vibração, brilho, bateria e conectividade precisam conversar com os serviços/Settings APIs do Android hospedeiro. Não criar botões falsos que apenas mudam um texto local.
- O APK não contém nem substitui uma ROM Android 10. Ele usa o Android instalado no telefone e pode respeitar Android 10 como API mínima. Uma GSI é imagem de sistema para uma partição/boot compatível, não código de sistema que se embute dentro de um APK.
- Toda troca entre telas precisa preservar a Activity principal e voltar corretamente de cada aplicativo. Nenhuma abertura de WebApp pode encerrar o processo.

## Referência visual e funcional por página

| Página(s) do PDF | Conteúdo obrigatório |
|---|---|
| 1 | Aviso de luzes piscantes e inversão de cores, com confirmação explícita. |
| 2 | Tela de bloqueio: horário, data, wallpaper, estado e gesto para cima. |
| 3 | Desbloqueio por padrão em grade 3×3; o PDF indica que a senha é o padrão triangular já usado no projeto. Não inventar outro padrão. |
| 4 | Tela de emergência com teclado numérico, botão de chamar e fechar. |
| 5 | Página 1 da tela inicial: relógio/data, widget de clima, ícones, dock e wallpaper. |
| 6 | Página 2 da tela inicial com Frutris e Cobrinha; dock permanece. |
| 7 | Calculadora com operação, apagar, sinal, decimal e resultado. |
| 8 | Configurações principais: Rede, Conexões, Aparelho e Sistema. |
| 9 | Wi-Fi: lista de redes disponíveis, estado de conexão e pedido de senha. A ativação deve refletir o Wi-Fi real do telefone. |
| 10 | Bluetooth: ativação/desativação e estado real do adaptador. |
| 11 | Som e vibração: silencioso, volume e vibração vinculados aos controles nativos disponíveis. |
| 12 | Tela: brilho e tempos de bloqueio 15 s, 30 s, 1 min, 2 min e 5 min. |
| 13 | Sobre: nome/modelo/versão, atualizações, Wi-Fi, rede e endereço IP real quando acessível. |
| 14–16 | Tela apagada/bloqueada e instrução para pressionar o botão lateral. |
| 17 | Mensagens sem internet: estado offline original. |
| 18 | Y sem internet: estado offline original. |
| 19–21 | Galeria: pastas Câmera, Downloads e Wallpapers, com grade e visualização das imagens. |
| 22–23 | Telefone: abas Recentes, Emergência e Discagem. O ato de ligar deve usar o discador/serviço do Android e pedir confirmação adequada. |
| 24 | Painel de notificações com limpar tudo e visualização das notificações reais permitidas pelo sistema. |
| 25 | Tela de aplicativos recentes, com estado vazio e retorno aos aplicativos abertos. |
| 26 | Frutris: tela de jogo, etapa, peças, guardar/próximo e controles. |
| 27–28 | Cobrinha: tela inicial, jogo em execução, pontuação, recorde e fim de jogo/reiniciar. |

## Itens que não podem ser declarados concluídos sem teste

1. Desbloqueio: sequência triangular original verificada com a implementação de origem.
2. Persistência: preferências, posição dos jogos, dados locais e aviso confirmado.
3. Conectividade: Wi-Fi sem internet, internet móvel, troca de rede, offline e reconexão.
4. WebApps: abrir, navegar, voltar para o shell e retomar sem fechar o processo.
5. Configurações: cada item deve consultar/alterar o estado verdadeiro do Android ou abrir o painel nativo correspondente; sem fingir controle privilegiado que um APK normal não possui.
6. Compatibilidade: Android 10/API 29 até versões atuais suportadas, com testes em emulador e dispositivo real.
7. Recursos: áudio, vídeo, ícones, wallpapers e todos os arquivos originais devem ser inventariados; não omitir mídia silenciosamente.

## Estado do APK 0.1.0

O 0.1.0 publicado é somente um protótipo técnico: launcher nativo simplificado e uma Activity WebView por aplicativo. Ele não implementa a tela de bloqueio, o padrão, emergência, configurações completas, shade, recentes e todos os estados mostrados no PDF. Não deve ser apresentado como o porte final ou como reconstrução fiel do Android 10.
