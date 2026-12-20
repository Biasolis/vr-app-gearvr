<div align="center">

<img src="res/drawable-nodpi/logo.png" width="140" alt="Logo do VRApp">

# VRApp

### Uma segunda vida para o Samsung Gear VR

*Engenharia reversa assistida por IA para reativar um headset que perdeu o suporte.*

[![Android 12](https://img.shields.io/badge/Android-12-3DDC84?style=flat-square&logo=android&logoColor=white)](#-compilar-e-instalar)
[![OpenGL ES 2](https://img.shields.io/badge/OpenGL%20ES-2.0-5586A4?style=flat-square&logo=opengl&logoColor=white)](#-estrutura)
[![Sem root](https://img.shields.io/badge/root-n%C3%A3o%20precisa-success?style=flat-square)](#-compilar-e-instalar)
[![Licença Apache 2.0](https://img.shields.io/badge/licen%C3%A7a-Apache%202.0-blue?style=flat-square)](LICENSE)

[![Buy me a coffee](https://img.shields.io/badge/Buy%20me%20a%20coffee-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=000000)](https://buymeacoffee.com/biasolileonardo)

<img src="docs/img/launcher.jpg" width="820" alt="Launcher do VRApp visto pelas duas lentes">

</div>

---

## 💡 A história

No Android 12 (One UI 4), o serviço do Gear VR virou apenas um aviso de fim de suporte. O headset
continuava perfeito, com sensores, touchpad e botões, mas sem software que o usasse.

O VRApp resolve isso por outro caminho: em vez de tentar ressuscitar o sistema antigo, ele
**conversa direto com o hardware** e traz um ambiente VR próprio. Não depende do serviço da
Samsung, dos apps da Oculus nem de root.

## 🤖 Feito com inteligência artificial

Este projeto é uma experiência prática de **IA aplicada à engenharia reversa**: descobrir como um
hardware abandonado funciona e escrever software novo para ele.

<div align="center">

[![Claude](https://img.shields.io/badge/Claude-Anthropic-D97757?style=for-the-badge&logo=anthropic&logoColor=white)](https://www.anthropic.com/claude)
[![Gemini](https://img.shields.io/badge/Gemini-Google-8E75B2?style=for-the-badge&logo=googlegemini&logoColor=white)](https://gemini.google.com)

</div>

**Claude** (Anthropic) e **Gemini** (Google) apoiaram o desenvolvimento, ao lado de quem usava o
headset, testava e dizia o que não estava bom.

```mermaid
flowchart LR
    A[Headset sem suporte] --> B[Analisar firmware e USB]
    B --> C[Decifrar sensores e controles]
    C --> D[Escrever o app]
    D --> E[Testar no rosto]
    E -->|ajustar| D
    E --> F[VRApp]
```

### 🔬 O que a engenharia reversa revelou

O serviço do firmware (`GearVRService` 3.9) é só uma casca de fim de suporte, com cerca de
630 KB. Não havia o que destravar. Já o headset se apresenta por USB como um dispositivo comum
(`04e8:a500`, "sec_hmt Gear VR"), com três interfaces HID:

| Interface | O que entrega | Como o Android enxerga |
|---|---|---|
| 0 | Sensor de movimento do headset, pacotes de 64 bytes, cerca de 500 por segundo | `hidraw` |
| 1 | Touchpad, voltar, volume e sensor de rosto | Mouse |
| 2 | Teclas | Teclado |

**Controles**, lidos pelo app como eventos de mouse:

| Sinal | Significado |
|---|---|
| Botão primário + movimento | Toque e deslize no touchpad |
| Botão secundário | Voltar |
| Roda | Volume |
| Salto de `-127, -127` | Headset colocado no rosto |
| Salto de `+127, +127` | Headset retirado |

**Sensor de movimento** (interpretação dos pacotes, no estilo dos rastreadores Oculus):

| Bytes | Conteúdo |
|---|---|
| 0 | Identificador do relatório (`0x01`) |
| 1 | Número de amostras |
| 2 e 3 | Contador de tempo |
| 6 e 7 | Temperatura, em centésimos de grau |
| 8 em diante | Blocos de 16 bytes: aceleração e giroscópio, cada um com três valores de 21 bits |

A decodificação foi conferida pela gravidade: a aceleração em repouso deu **9,78 m/s²**. O app
ainda **não usa** esse sensor. O rastreamento atual vem do giroscópio do celular, a 500 Hz, com
previsão de movimento.

## 🎮 O que tem

<div align="center">
<table>
<tr>
<td align="center"><img src="docs/img/montanha-russa.jpg" width="400" alt="Montanha-russa"><br><b>Montanha-russa</b></td>
<td align="center"><img src="docs/img/saturno.jpg" width="400" alt="Saturno no sistema solar"><br><b>Sistema solar</b></td>
</tr>
<tr>
<td align="center"><img src="docs/img/cinema.jpg" width="400" alt="Sala de cinema"><br><b>Cinema</b></td>
<td align="center"><img src="docs/img/tiro-ao-alvo.jpg" width="400" alt="Tiro ao alvo"><br><b>Tiro ao alvo</b></td>
</tr>
<tr>
<td align="center"><img src="docs/img/ilha.jpg" width="400" alt="Ilha das moedas"><br><b>Ilha das moedas</b></td>
<td align="center">🧠 <b>Perguntas</b> com teclado virtual<br>🌐 <b>Navegador</b><br>📷 <b>Realidade aumentada</b><br>🖥️ <b>Monitor do PC</b></td>
</tr>
</table>
</div>

| Recurso | Descrição | Situação |
|---|---|---|
| Launcher | Tela inicial no estilo do Oculus Home, com seleção pelo olhar | ✅ Testado no headset |
| Montanha-russa | Circuito 3D de cerca de 500 m | ✅ Testado no headset |
| Sistema solar | Olhe para ver os dados, toque para chegar perto | ✅ Testado no headset |
| Tiro ao alvo | Rodadas de 60 s, com recorde | ✅ Testado no headset |
| Perguntas | 10 por rodada, teclado virtual e ranking | ✅ Testado no headset |
| Ilha das moedas | Personagem controlado pelo touchpad | ✅ Testado no headset |
| Cinema | Três salas: cinema, home theater de 300" e ao ar livre | 🟡 Testado; falta um filme real |
| Fotos e vídeos 360° | Projeção equirretangular | 🟡 Falta testar com mídia real |
| Navegador | Páginas em tela grande, com teclado virtual | 🟡 Só abertura de página testada |
| Realidade aumentada | Câmeras traseiras ao vivo, com menu flutuante | 🟡 Falta testar no headset |
| Monitor do PC | Tela do computador dentro do VR (fase 1, só imagem) | 🔴 Transmissão ainda não testada |

## 🕹️ Controles

| No Gear VR | Ação |
|---|---|
| Olhar + toque no touchpad | Seleciona |
| Deslizar | Muda de página, rola ou movimenta, conforme a tela |
| Voltar (um clique) | Volta um nível |
| Voltar (segurar 5 s) | Pergunta se quer sair |
| Volume | Ajusta o som |
| Tirar do rosto | Apaga a tela; colocar de volta acende e alinha a vista |

## 🛠️ Compilar e instalar

Desenvolvido e testado em um **Galaxy S10e (SM-G970F, Android 12)** com um Gear VR de conector
USB-C (SM-R323). Outros aparelhos não foram testados.

Precisa do Android Studio (usa o Java dele), do SDK com `platforms;android-36` e
`build-tools;36.0.0`. Não usa Gradle.

```powershell
.\build.ps1
adb install -r out\opengearvr.apk
```

Na primeira compilação o script cria o `debug.keystore`. Ele fica fora do git. **Guarde uma
cópia:** um APK assinado com outra chave não atualiza o app já instalado.

Ao encaixar o celular no headset, o Android pergunta se o VRApp pode abrir para esse acessório.
Marque "Sempre".

### Mídia

| Pasta no celular | Conteúdo |
|---|---|
| `Movies`, `Download`, `Pictures`, `DCIM/Camera` | Filmes para o cinema |
| `VR360`, ou arquivos com "360" no nome | Fotos e vídeos 360° |

## 🖥️ Monitor do PC

O Gear VR ocupa a porta USB, então o uso normal é por Wi-Fi. No Windows, precisa de Python,
ffmpeg e Git (usa o `openssl` que vem com ele).

```powershell
python pc\vrapp_monitor.py              # rede local
python pc\vrapp_monitor.py --usb        # teste pelo cabo, com: adb reverse tcp:47800 tcp:47800
python pc\vrapp_monitor.py --monitor 1  # outro monitor
```

Depois abra **Monitor do PC** no VRApp. Na primeira vez, compare o código dos óculos com o do
terminal e responda `s`. A conexão usa TLS, e o celular fixa o certificado do PC no primeiro
pareamento. Permita o Python no firewall **somente em redes privadas**.

As próximas fases estão em [docs/PLANO_MONITOR.md](docs/PLANO_MONITOR.md).

## 📁 Estrutura

| Arquivo | Responsabilidade |
|---|---|
| `src/.../MainActivity.java` | Sensores, controles, telas e desenho |
| `src/.../Shaders.java` | Cenários e correção das lentes (OpenGL ES 2) |
| `src/.../Menu.java` | Launcher |
| `src/.../Coaster.java`, `Solar.java`, `Targets.java`, `Quiz.java`, `Island.java` | Experiências e jogos |
| `src/.../Browser.java`, `Passthrough.java`, `PcMonitor.java` | Navegador, câmera e monitor |
| `pc/vrapp_monitor.py` | Programa do PC |

O pacote ainda se chama `br.leo.opengearvr`, o nome inicial do projeto.

## ⚠️ Limites

- Só rastreia o giro da cabeça, não a posição.
- Sem o modo de tela especial da Samsung, há algum atraso e borrão de movimento.
- Não roda os aplicativos originais do Gear VR.
- Na realidade aumentada as duas vistas usam a mesma câmera, sem profundidade 3D. Ande com
  cuidado usando o headset.

## ☕ Apoie o projeto

Se o VRApp deu uma segunda vida ao seu Gear VR, você pode me pagar um café:
[buymeacoffee.com/biasolileonardo](https://buymeacoffee.com/biasolileonardo)

## 📜 Licença

[Apache 2.0](LICENSE). Ao redistribuir, mantenha a licença e os avisos do arquivo [NOTICE](NOTICE).

## 🙏 Créditos

As experiências foram recriadas do zero, inspiradas em
[VRRollerCoaster](https://github.com/VRRollerCoaster) e
[GearVRf-Demos](https://github.com/gearvrf/GearVRf-Demos). Samsung, Gear VR, Oculus, Claude e
Gemini são marcas de seus donos. Este projeto não tem ligação oficial com essas empresas.
