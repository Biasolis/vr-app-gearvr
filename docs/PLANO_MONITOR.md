# Plano: VRApp como monitor (e vários monitores) do PC

Inspirado na área de trabalho remota do Meta Quest. Ainda não implementado.

## O que o PC tem (verificado em 2026-12-19)

- NVIDIA GeForce RTX 2060: codifica H.264 por hardware (NVENC), sem pesar no processador.
- 3 monitores ligados.
- Wi-Fi 802.11ac em 5 GHz, enlace de 400 Mbps.
- ffmpeg não está instalado.

## Restrição principal

O Gear VR ocupa a porta USB-C do celular, então **a ligação é só por Wi-Fi**.

## Arquitetura

    PC: captura da tela -> NVENC (H.264 de baixa latência) -> rede local
    S10e: MediaCodec (decodifica por hardware) -> textura -> tela no VR
    S10e -> PC: cursor pelo olhar, cliques e rolagem pelo touchpad

- Lado do PC: um programa pequeno nosso, que usa o ffmpeg para capturar e codificar e
  envia só para o celular pareado.
- Segurança: pareamento por código mostrado no VR, conexão cifrada, aceita só na rede local.
  Quem controla o mouse e o teclado controla o PC, então isso vem antes do controle remoto.
- Alternativa pronta: Sunshine (servidor) + Moonlight (cliente). Funciona bem, mas o cliente
  seria um app de terceiros, o que contraria o objetivo do VRApp.

## Fases

| Fase | Entrega | Como validar | Esforço |
|---|---|---|---|
| 1 | Um monitor espelhado, só imagem | Ler texto e assistir a um vídeo; medir atraso | Médio |
| 2 | Cursor pelo olhar, clique e rolagem; teclado virtual | Abrir um programa e navegar | Médio |
| 3 | Os 3 monitores existentes, em arco ao redor | Trocar de tela olhando | Médio |
| 4 | Monitores virtuais extras | Arrastar uma janela para a tela nova | Alto |
| 5 | Ajustes: tamanho, distância, curvatura; ver o teclado real pela câmera | Uso de 30 minutos | Baixo |

A fase 4 exige instalar um **driver de monitor virtual** no Windows. É uma mudança no
sistema do PC, a decidir quando chegar a hora, escolhendo um driver assinado e de código aberto.

## Limites que esperar

- **Nitidez:** cada olho vê cerca de 1140 x 1080 pixels do celular, através das lentes.
  Um monitor 1080p dentro do VR fica bem menos nítido que o real. Para texto, usar escala
  de 125% a 150% no Windows, ou um monitor virtual em 1280 x 720.
- **Atraso:** estimativa de 50 a 100 ms por Wi-Fi. Serve para trabalho leve e vídeo, não
  para jogos rápidos.
- **Sem rastreamento de posição:** as telas acompanham o giro da cabeça, mas não dá para
  aproximar o corpo delas.
- **Conforto:** o celular esquenta e a bateria cai. Sem carregar, esperar em torno de 1 hora
  (o USB do headset permite alimentar o celular, a confirmar neste modelo).

## Decisões para o Leonardo

1. Seguir com programa próprio no PC (recomendado) ou usar Sunshine/Moonlight?
2. Instalar o ffmpeg no PC?
3. Na fase 4, aceitar instalar um driver de monitor virtual?
