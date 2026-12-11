# Auditoria integral do Algorithomus original — base Android 10

Data da auditoria: 11/12/2026  
Repositório de destino: `768ull/Algorithomus-Nativo-Para-Android`  
Repositório Android anterior: `768ull/Algorithomus` (privado)

## Conclusão principal

O APK de teste 0.1.0 não falhou por falta dos arquivos do site: a maior parte do código original foi empacotada em `assets/site`. O problema visual é arquitetural. A `MainActivity` atual ignora `assets/site/index.html` e cria uma tela própria com relógio e cartões genéricos. Assim, os 43 scripts e as 15 folhas de estilo que compõem o simulador original nunca são iniciados. A `WebAppActivity` abre somente as páginas individuais dos nove aplicativos.

Portanto, não basta corrigir o emulador ou acrescentar ícones: é necessário restaurar o ponto de entrada e o fluxo de navegação do produto original.

## Pacote original analisado

A release `Algorithomus` do repositório nativo contém `New.Folder.zip`, que é um pacote APK Android empacotado com extensão ZIP. A auditoria verificou CRC válido e inventariou os arquivos internos.

| Medida | Resultado |
|---|---:|
| Entradas no pacote | 914 |
| Arquivos extraídos (sem diretórios) | 796 |
| Tamanho descompactado declarado | 59.425.116 bytes |
| Arquivos em `assets/site` | 259 |
| Tamanho de `assets/site` | 23.872.253 bytes |
| Arquivos lógicos em `assets/media` | 127 |
| Tamanho de `assets/media` | 26.406.353 bytes |
| Arquivos auxiliares em config/data/offline | 6 |

SHA-256 de `New.Folder.zip`:  
`546560309bffb5b8fa7de143e5de2428f3eb0ead4596f42f4f01d4dcc0c812d7`

O pacote contém também `AndroidManifest.xml`, três arquivos DEX, recursos Android e assinatura. A classe Android de aplicação que foi decompilada é `br.com.algorithomus.app.MainActivity`.

## Estrutura do simulador original

A página de entrada é `assets/site/index.html`. Ela carrega 43 scripts JavaScript e 15 folhas CSS. O HTML tem 107 IDs de elementos usados pelo sistema. O JavaScript cria os nove mini-apps em iframes e coordena o estado do aparelho.

A página raiz contém ou coordena:

- aviso inicial de conteúdo visual intenso;
- inicialização, carregamento e efeitos de boot;
- aparelho, botões laterais, carregamento e tela apagada;
- tela bloqueada, horário, data e desbloqueio;
- teclado de emergência e chamadas;
- duas páginas da tela inicial, widgets, dock e ícones;
- barra de estado, painel de notificações e notificações persistidas;
- aplicativos abertos, congelamento, recentes e navegação de voltar/início;
- volume, áudio, vibração, efeitos de glitch e estados de energia;
- fluxo de atualização/conectividade;
- Diário Pessoal, narrativa, terminal, mídia e encerramento.

Os módulos centrais identificados incluem `core/boot-loader.js`, `core/lock.js`, `core/navigation.js`, `core/notifications.js`, `core/device.js`, `core/network.js`, `core/calls.js`, `core/story.js`, `core/home-layout.js` e `core/diary-test.js`. O arquivo do Diário Pessoal tem aproximadamente 112 KB e contém sequências narrativas e de mídia; não é um aplicativo simples de notas.

## Os nove mini-apps originais

| App | Arquivos | JavaScript | CSS | HTML | Tamanho aproximado |
|---|---:|---:|---:|---:|---:|
| Calculadora | 7 | 4 | 2 | 1 | 25,8 KB |
| Cobrinha | 15 | 9 | 4 | 1 | 64,8 KB |
| Configurações | 18 | 12 | 5 | 1 | 71,6 KB |
| Galeria | 31 | 12 | 4 | 1 | 18,3 MB |
| Mensagens | 29 | 8 | 4 | 1 | 416,9 KB |
| Diário Pessoal | 14 | 3 | 4 | 2 | 761,3 KB |
| Telefone | 8 | 5 | 2 | 1 | 23,2 KB |
| Frutris | 18 | 12 | 5 | 1 | 140,6 KB |
| Y | 26 | 7 | 3 | 1 | 357,0 KB |

Cada app possui seu próprio HTML, lógica, estilos e recursos. O original também inclui a página de rabiscos usada pelo Diário Pessoal.

## Persistência, rede e recursos do navegador

A inspeção estática encontrou uso de `localStorage` e `sessionStorage`, áudio e `AudioContext`, `postMessage` entre shell e mini-apps, `requestAnimationFrame`, `AbortController`, canvas, eventos de teclado, vibração e observadores de layout. A lógica não pode ser substituída por telas sem estado.

As chaves de persistência encontradas incluem `cfg:v1`, `algo_wifi_ok`, `algo_wifi_clues`, estado de contatos e conversas de Mensagens. As chamadas ao servidor incluem grupos `/api/diary/`, `/api/messages/` e `/api/` para o fluxo de Y e Wi-Fi, além de `/api/calculator-check`, `/api/wifi-check` e `/api/wifi-forget`. A implementação Android precisa preservar a origem oficial, cookies, armazenamento DOM, navegação e as chamadas autenticadas do site.

## Mídia e lacunas do espelho offline

O pacote tem 127 arquivos lógicos de mídia em `assets/media`, além dos recursos já presentes na árvore do site. O manifesto de mídia lista áudios OGG e caminhos de fallback. O manifesto separado de mídia de PDF descreve 39 imagens incorporadas naquele documento de referência.

O relatório `assets/config/site-mirror-report.json` registra 259 recursos baixados e 196 URLs que retornaram HTTP 404 no espelhamento de 10/11/2026. Entre elas estão áudios e vídeos do Diário Pessoal e arquivos de áudio de Mensagens. O diretório local de vídeo está vazio. Isso significa que **a cópia offline atual não pode ser declarada completa para todas as sequências de mídia**. Esses caminhos precisam ser reconciliados com a release original e com o servidor oficial; não devem ser silenciosamente substituídos por arquivos vazios.

O `resource-manifest.json` atual tem status `scaffold`; ele ainda não é um manifesto funcional completo e não deve ser usado como prova de que todos os recursos foram resolvidos.

## Comparação com o porte Android atual

### Base híbrida anterior

O APK-base de `New.Folder.zip` usa uma única Activity Android em tela cheia com WebView para abrir o endereço oficial `https://algorithomus.com.br/`. Quando offline, a Activity mantém essa mesma origem e intercepta as requisições do site para servir `assets/site/**`. O código decompilado configura JavaScript, DOM storage, cookies, reprodução de mídia e recuperação de renderer. Esse comportamento preserva a página raiz e seus nove mini-apps como foram concebidos.

Essa implementação é uma referência útil para manter o produto original funcional, mas ainda precisa ser fortalecida: a detecção de internet é permissiva, a troca online/offline é simples e a integração de volume/rede com o Android hospedeiro precisa ser auditada. Ela não deve ser copiada sem testes.

### APK nativo 0.1.0

O APK 0.1.0 atual implementa uma home genérica nativa e nove rotas WebView separadas. O asset `assets/site/index.html` está presente no APK, mas a `MainActivity` não o carrega. Por isso, a tela mostrada na captura é diferente do Algorithomus original: o código raiz está armazenado, mas o fluxo de inicialização, bloqueio, home, notificações, recentes, chamadas, estados e efeitos não roda.

## Requisitos para a reconstrução

1. Não descartar nenhum arquivo original. Manter uma cópia integral, identificável por SHA-256, dos 796 arquivos extraídos e dos recursos da release.
2. Restaurar a experiência raiz original em primeiro lugar, sem substituir a tela inicial por cartões genéricos.
3. Preservar os nove apps, seus iframes/bridge, estado, armazenamento e navegação; não criar versões vazias ou simplificadas.
4. Conectar os recursos que podem ser oferecidos por um APK normal aos serviços Android reais: conectividade, bateria, áudio/volume, vibração e abertura segura dos painéis de configurações/discador.
5. Não fingir que um APK normal pode ligar/desligar silenciosamente Wi-Fi ou Bluetooth, ler todas as notificações ou controlar a tela de bloqueio do sistema. Quando o Android 10 ou versões posteriores restringirem uma ação, abrir o painel nativo adequado e sincronizar o estado real.
6. Preservar a origem oficial e o fallback local na mesma origem; verificar os endpoints online e mapear os recursos ausentes do espelho.
7. Testar cada tela descrita em `docs/REFERENCIA-FUNCIONAL-DO-PDF.md`, cada um dos nove mini-apps, os fluxos de áudio/vídeo e a troca de rede. Compilação sozinha não conta como validação funcional.

## Estado desta auditoria

Esta é uma auditoria estrutural e estática do pacote APK-base, das árvores HTML/CSS/JS e do código Android decompilado que estava disponível na release pública do repositório nativo. O inventário de arquivos e hashes foi gerado para permitir conferência individual. A auditoria adicional do APK offline e do pacote V1–V4 no repositório privado anterior foi iniciada em `.github/workflows/audit-android-packages.yml`; os resultados dessa execução ainda precisam ser incorporados antes de declarar a comparação dos APKs antigos concluída.


## Revisão 0.2.0 — restauração do ponto de entrada original

O launcher genérico foi desativado como ponto de entrada. `MainActivity` agora direciona para `AppInfo.ROOT`, que abre `https://algorithomus.com.br/` (ou a cópia local no mesmo domínio) por meio do `WebViewAssetLoader`. Isso permite que o código original da página raiz inicialize seu próprio aparelho simulado e crie/navegue entre os nove mini-apps como no projeto original.

O Android Back é entregue a `window.Celular.nav.back()` em vez de encerrar a Activity. A camada Android monitora `ConnectivityManager.registerDefaultNetworkCallback`: quando a internet validada some, novas requisições do domínio oficial usam os assets locais; quando volta, as novas requisições podem usar novamente o servidor, sem reiniciar a página atual.

O CI passou a verificar a presença de `js/main.js`, `core/navigation.js`, `core/lock.js`, `core/notifications.js`, `core/device.js`, `core/network.js`, e a igualdade entre o número de arquivos `assets/site` extraídos e incluídos no APK. Também verifica que a página raiz ainda carrega ao menos 40 scripts e 15 folhas CSS.

**Isso corrige a substituição visual genérica e restaura a experiência original, mas ainda não é a conversão nativa completa.** A conversão do shell para Views/Activities Android será feita preservando a implementação original como referência e sem apagar os arquivos de origem. Há limites do Android 10+ para controles privilegiados (Wi-Fi, Bluetooth, leitura de notificações e bloqueio do sistema), que devem ser ligados a APIs/painéis reais em vez de simular que o APK tem privilégios de sistema.


## Correção da auditoria do repositório anterior

A inspeção do APK `algorithomus_offline_hibrido_assinado.apk` do repositório anterior foi concluída no workflow de auditoria #3. O relatório inicial dizia `rootHtml=false` porque procurava somente `assets/site/index.html`. Esse critério estava errado para aquele APK: ele usa o diretório **`assets/www/`**.

Dados confirmados desse APK anterior:

- SHA-256: `aa2856f63d9816f548b5ae43fe9577c1b02529f622dfb8862e080d0c2c901c53`.
- ZIP/APK íntegro: 292 entradas, CRC válido, 24.175.718 bytes descompactados.
- 257 entradas sob `assets/`; a página raiz está em `assets/www/index.html` (26.855 bytes).
- Inclui todos os nove diretórios `assets/www/apps/*`, com seus HTML, CSS, JS e mídias; inclui `assets/www/js/core/` e os recursos de áudio e imagem.
- O arquivo `algorithomus_assinado_V1_V2_V3_V4.zip` tem três entradas e contém o mesmo APK híbrido, não quatro APKs distintos. O SHA-256 do ZIP é `f968a0b5dedad846d2484d18009f633eef6ca2d19a50de043840f39b179cb13d`.

A `MainActivity` antiga foi decompilada integralmente. Ela criava um único WebView em tela cheia, carregava `https://algorithomus.com.br/` quando online e servia `assets/www/**` pela mesma origem quando offline. Configurava JavaScript, DOM storage, cookies, reprodução de mídia, bloqueio de zoom/scroll e nudges de pausa/retorno para áudio e iframes. A transição offline era disparada por erro de rede, mas não usava callback de conectividade validada; também permitia file/content access. A implementação 0.2.0 preserva o fluxo raiz original e melhora esses pontos com `WebViewAssetLoader`, validação de internet e `ConnectivityManager.NetworkCallback`.

Portanto, corrijo a conclusão anterior: **o APK antigo já continha a página raiz e o simulador completo sob `assets/www/`**. Não faltava a página raiz; o verificador anterior é que consultava o caminho errado.
