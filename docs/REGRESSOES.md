# Ajustes que quebraram outros

[Índice](INDEX.md) · [Testes](TESTES.md) · [Restrições](RESTRICOES.md)

Leia antes de mudar a leitura, o preenchimento dos balões ou o desenho da tradução. Registre aqui todo caso novo,
no mesmo PR que o corrige.

## Casos

| Mudança | O que quebrou | Correção | O que protege hoje |
| --- | --- | --- | --- |
| v0.0.69: o texto passou a seguir a forma do balão | Textos em balões colados ficaram por cima uns dos outros | v0.0.70 (#73): cada linha usa só o espaço mais perto do próprio bloco | Só a conferência manual |
| Atualização vinda do Mihon | Extensões feitas para a biblioteca 1.4 pararam de carregar | v0.0.93 (#97) | Só a conferência manual |
| v0.0.94 (#102): busca de atualização pelas páginas do GitHub quando a API recusa | A tela de atualização ficava sem as notas da versão | v0.0.101 (#112) | `ReleaseNotesPageTest` |
| v0.0.100 (#109): pintura limitada ao contorno arredondado do balão | Sobravam pedaços de letras japonesas nos cantos | v0.0.102 (#114): a caixa das letras originais também é pintada | Só a conferência manual |
| v0.0.104 (#117): perguntar de novo sobre os balões que o modelo marca como ruído | Rabiscos e rostos lidos como texto ganhavam uma frase inventada | #118: só pergunta de novo sobre frases dentro de balões | `MissingBlocksTest`, `BubbleReaderTest` |

O desenho na tela (`TranslationRenderer`) quase não tem testes automáticos. Por isso os casos de posição e pintura
dependem de olhar as páginas.

## Antes de lançar uma versão

1. Rode `./gradlew check`.
2. Repita a etapa alterada em capítulos já salvos, com o código de antes e o de depois. Use pelo menos um em inglês
   e um em japonês, e inclua o capítulo que motivou cada caso da tabela na mesma etapa.
3. Liste todo bloco que mudou e olhe cada um na página. Um bloco que mudou sem motivo é uma regressão.
4. Siga o efeito pelas etapas seguintes: glossário, revisão, cada tradutor, pintura e desenho. O caso da v0.0.104
   apareceu numa etapa diferente da que foi alterada.
5. Escreva no PR quais capítulos foram conferidos e o que não foi testado no celular.

As páginas dos capítulos têm direitos autorais e não entram no repositório.

## Ao corrigir uma regressão

Escreva um teste que falhe no código anterior sempre que a regra puder ser testada sem Android. Se não puder,
anote “Só a conferência manual” na tabela.
