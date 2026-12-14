# Categorias de fundos especiais

272 imagens organizadas por categoria (165 até a 1.0.36; 107 incluídas em 14/12/2026, ver abaixo). Os nomes dos arquivos existentes permanecem iguais, preservando as marcações de coleção (`background|arquivo`).

Abas: Todos, Localidades, Aniversário, Dia da Comunidade, GO Fest, GO Tour, Mega Evolução, Wild Area, Temporadas, Líderes de equipe e Eventos especiais. As categorias também estão disponíveis na tag Fundo especial em Definir nome e na tela de nome sugerido.

## Fundos adicionados e prévias

- Aniversário: 10º aniversário do Mewtwo, com globo terrestre e logotipo originais.
- Dia da Comunidade 2026: a prévia inclui a Poké Bola grande sobre a paisagem existente.
- Mega Evolução: `sb_GoTour2026_mega.png` foi movido de GO Tour para a pasta `mega_evolucao`, mantendo a chave da coleção. A prévia inclui o símbolo Mega.

As prévias são composições estáticas de texturas originais, renderizadas em segundo plano e mantidas em cache. Não reproduzem a animação do jogo e não são utilizadas como referências pelo reconhecimento. As camadas ficam em `app/src/main/assets/background_layers`.

Procedência: catálogo Addressables 926 do aparelho conectado. Efeito `bgfx_10thAnniGlobe`, bundle `6a862092731874c75f1283cefdb33524`; efeito `bgfx_Mega`, bundle `0d8607e5f34b5d48fd8f113bc89ec69a`. Extrações e manifesto em `reference-assets/background-effects-2026`. Comunidade: `bgfx_CommunityDay_2026`, bundle `50aa8253d1f7b2eaa5ee393bd6db892d`, documentado em `reference-assets/community-background-2026`.

## Reconhecimento

`SpecialBackgroundCatalog` centraliza a classificação. O prefixo `lc_` tem precedência sobre nomes de eventos. As demais imagens usam a pasta e, como alternativa, o nome do arquivo.

O comparador exige distância <= 1,8 e vantagem de 0,8 sobre a referência normal e sobre outra categoria. São limites iniciais, ainda sem calibração abrangente de todas as categorias. Uma referência especial forte pode coexistir com a indicação de sortudo.

Quatro fases do Vulpix foram capturadas. A fase 0 mostra o fundo normal; as demais mostram a Poké Bola. Fases 1 e 3 são referências, enquanto a fase 2 é usada apenas no teste: resultado COMMUNITY_DAY; fase 0 retorna categoria nula. A leitura ainda analisa um quadro e não garante identificar um fundo especial quando a captura mostra somente a fase normal. Mewtwo e Mega precisam de calibração com capturas reais para validar reconhecimento automático.

## Validação

Compilação debug aprovada; 14 testes passaram (7 de categorias/fundos e 7 de regressão de leitura). No telefone, as três prévias foram renderizadas pelo Android e a reutilização do cache foi confirmada. As imagens resultantes foram inspecionadas.

## Atualização de 14/12/2026

Comparação com [PokeMiners/pogo_assets](https://github.com/PokeMiners/pogo_assets/tree/master/Images/LocationCards) (263 cartões, último commit em 23/10/2026) e com a [lista de fundos do Dittobase](https://www.dittobase.com/pokemon-go/backgrounds) (lançamentos até 11/12/2026). Entraram 107 fundos, gravados em PNG sem perda, no máximo 512 px.

- Nomes de arquivo: os do PokeMiners, que são as chaves da coleção. Para os que só existem no Dittobase foram criados nomes no mesmo padrão: `lc_2026_jp_blue`, `sb_Champions_2026`, `sb_Duolingo_2026`, `lc_pokelid_gunma`, `sb_GOWA2026_Global`, `sb_Moonlight_2026`, `lc_TimesSquare_2026`, `lc_pokemonPark`, `sb_GoFest2025_zacian` e `sb_GoFest2025_zamazenta`.
- Imagem: 104 vêm do Dittobase, que mantém o enquadramento da ficha do Pokémon, igual às imagens já incluídas. Desde outubro o PokeMiners publica parte dos cartões reenquadrados para o perfil de treinador, e alguns `sb_` são só uma camada transparente (`sb_GoFest2026_mewtwo`). Só `lc_CR_2026_001`, `lc_pokelid_nagano` e `lc_2026_BR_001` (este do Dittobase com nome do PokeMiners) não têm equivalente com data no Dittobase; podem ainda não ter sido lançados.
- Fora: `sb_black` (marcador vazio no PokeMiners) e `sb_MidAutumn` (no PokeMiners é só o degradê de uma camada).
- Já estavam no app com outro nome, conferido visualmente: Dark Skies (`sb_GoFest2025_Eternatus`), Stamp Rally Expo 2025 e Suita (`lc_OsakaEvent2025_01..03`), GO Tour 2023 Las Vegas (`lc_GoTour2023`), GO Wild Area 2024/2025, Pokopia, City Safari 2025 e Stamp Rally Taipei/Paris/Jeju.
- Categorias: `lc_` em Localidades; GO Fest 2025/2026 em GO Fest; GO Wild Area 2026 em Wild Area; Pokémon Horizons (`sb_s24_sep_2026`) em Temporadas; os demais `sb_` em Eventos especiais.

As imagens novas também passam a ser referências do reconhecimento. Ainda não há capturas reais que validem cada uma.

Ordem no seletor de fundo do nome sugerido: data do primeiro lançamento, do mais recente para o mais antigo, em `catalogs/background_release_dates.json` (Dittobase, consultado em 14/12/2026). Tem data para 261 dos 272 fundos; os 11 sem data (`lc_2026_BR_001`, `lc_2026_ppk_001`, `lc_CR_2026_001`, `lc_busanFireworksFestival_2025`, seis `lc_pokelid_*` e `sb_10thAnniversary_Mewtwo`) ficam no fim, por nome. Ao incluir fundos novos, inclua a data nesse arquivo.
