# Figurinhas – app Android

## Gerar o APK sem computador (GitHub)
1. Crie uma conta em github.com e um repositório novo (ex.: figurinhas).
2. Envie todos os arquivos desta pasta (inclusive a pasta .github) para o repositório, na branch main.
3. Aba Actions > "Build APK" > Run workflow (ou ele roda sozinho ao enviar).
4. Quando terminar, abra a execução e baixe o artefato "figurinhas-apk" (um zip com app-debug.apk).
5. No celular, extraia, abra o APK e permita "instalar apps desconhecidos".

## Gerar com Android Studio
Abra a pasta, espere sincronizar e use Build > Build APK(s).

## Como usar
- Imagem → figurinha estática (pacote "Minhas figurinhas").
- Vídeo → figurinha animada (até 6 s, ajustada para caber em 500 KB).
- Vídeo + áudio → MP4 com som, salvo em Movies/Figurinhas e aberto no WhatsApp.
  (WhatsApp não aceita áudio dentro de figurinhas; use áudio AAC/M4A.)
- Com 3+ figurinhas no pacote, toque em "Adicionar ... ao WhatsApp".
