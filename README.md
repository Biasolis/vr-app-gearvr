# VRApp

[![Buy me a coffee](https://img.shields.io/badge/Buy%20me%20a%20coffee-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=000000)](https://buymeacoffee.com/biasolileonardo)

App próprio para voltar a usar o **Samsung Gear VR** em um celular que perdeu o suporte oficial.
No Android 12 (One UI 4) o serviço do Gear VR é só um aviso de fim de suporte. O VRApp não
depende dele, nem dos apps da Oculus, nem de root.

Desenvolvido e testado em um **Galaxy S10e (SM-G970F, Android 12)** com um Gear VR de conector
USB-C (SM-R323). Outros aparelhos não foram testados.

## O que tem

| Recurso | Descrição | Situação |
|---|---|---|
| Launcher | Tela inicial no estilo do Oculus Home, com seleção pelo olhar | Testado no headset |
| Montanha-russa | Circuito 3D de cerca de 500 m | Testado no headset |
| Sistema solar | Olhe para ver os dados, toque para chegar perto | Testado no headset |
| Tiro ao alvo | Rodadas de 60 s, com recorde | Testado no headset |
| Perguntas | 10 por rodada, teclado virtual e ranking | Testado no headset |
| Ilha das moedas | Personagem controlado pelo touchpad | Testado no headset |
| Cinema | Três salas: cinema, home theater de 300" e ao ar livre | Testado; falta um filme real |
| Fotos e vídeos 360° | Projeção equirretangular | Falta testar com mídia real |
| Navegador | Páginas em tela grande, com teclado virtual | Só abertura de página testada |
| Realidade aumentada | Câmeras traseiras ao vivo, com menu flutuante | Falta testar no headset |
| Monitor do PC | Tela do computador dentro do VR (fase 1, só imagem) | **Transmissão ainda não testada** |

## Controles

| No Gear VR | Ação |
|---|---|
| Olhar + toque no touchpad | Seleciona |
| Deslizar | Muda de página, rola ou movimenta, conforme a tela |
| Voltar (um clique) | Volta um nível |
| Voltar (segurar 5 s) | Pergunta se quer sair |
| Volume | Ajusta o som |
| Tirar do rosto | Apaga a tela; colocar de volta acende e alinha a vista |

## Compilar e instalar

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

## Monitor do PC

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

## Estrutura

| Arquivo | Responsabilidade |
|---|---|
| `src/.../MainActivity.java` | Sensores, controles, telas e desenho |
| `src/.../Shaders.java` | Cenários e correção das lentes (OpenGL ES 2) |
| `src/.../Menu.java` | Launcher |
| `src/.../Coaster.java`, `Solar.java`, `Targets.java`, `Quiz.java`, `Island.java` | Experiências e jogos |
| `src/.../Browser.java`, `Passthrough.java`, `PcMonitor.java` | Navegador, câmera e monitor |
| `pc/vrapp_monitor.py` | Programa do PC |

O pacote ainda se chama `br.leo.opengearvr`, o nome inicial do projeto.

## Limites

- Só rastreia o giro da cabeça, não a posição.
- Sem o modo de tela especial da Samsung, há algum atraso e borrão de movimento.
- Não roda os aplicativos originais do Gear VR.
- Na realidade aumentada as duas vistas usam a mesma câmera, sem profundidade 3D. Ande com
  cuidado usando o headset.

## Apoie o projeto

Se o VRApp deu uma segunda vida ao seu Gear VR, você pode me pagar um café:
[buymeacoffee.com/biasolileonardo](https://buymeacoffee.com/biasolileonardo)

## Licença

[Apache 2.0](LICENSE). Ao redistribuir, mantenha a licença e os avisos do arquivo [NOTICE](NOTICE).

## Créditos

As experiências foram recriadas do zero, inspiradas em
[VRRollerCoaster](https://github.com/VRRollerCoaster) e
[GearVRf-Demos](https://github.com/gearvrf/GearVRf-Demos). Samsung, Gear VR e Oculus são marcas
de seus donos. Este projeto não tem ligação com eles.
