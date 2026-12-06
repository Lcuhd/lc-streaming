# LC Player Windows (`desktopApp`)

Módulo desktop do aplicativo **LC Player Windows**, desenvolvido em Kotlin utilizando Jetpack Compose Multiplatform para Windows.

## Recursos e Arquitetura

- **Motor de Reprodução de Mídia:** Utiliza a biblioteca `vlcj` (`uk.co.caprica:vlcj`) para renderização nativa de fluxos HLS/MPEG-TS de TV ao vivo, Filmes (VOD) e Séries via LibVLC.
- **Interface de Usuário:** Desenvolvida em Compose Multiplatform com suporte a controle remoto, navegação por teclado e navegação de foco.
- **Persistência Local:** Gerenciamento local de credenciais, progresso de reprodução e favoritos por lista.

## Agradecimentos e Licenciamento

Agradecemos à Caprica Software Limited pela gentil doação da licença VLCJ utilizada no LCPlayer para Windows.
