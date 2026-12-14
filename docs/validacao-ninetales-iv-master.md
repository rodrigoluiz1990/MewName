# Validação: Ninetales, Ninetales de Alola e IV Master

Consulta: 14/12/2026. Nenhuma combinação do app foi alterada; o usuário decidiu manter o critério de nível 40.

Os atributos do app coincidem com os da [API do calculador do Dittobase](https://www.dittobase.com/api/pokemon-for-calc?v=3) consultada nesta data: Ninetales 169/190/177 e Ninetales de Alola 170/193/177 (Ataque/Defesa/Stamina). Também coincidem com o Game Master registrado na [auditoria Dittobase × Stadium](auditoria-dittobase-stadium.md). Não há atributo mais novo a incorporar.

`master_iv_table.json` tem regras separadas, `NINETALES` e `NINETALESALOLA`, e `MasterIvBadgeCatalog.entriesFor` encaminha "Ninetales (Alola)" e "Vulpix (Alola)" para a regra regional.

## Combinações calculadas

Liga Master, mesma soma de IVs, sem piso de captura. Produto `(AtaqueBase+IV) × (DefesaBase+IV) × CPM² × floor((StaminaBase+IV) × CPM)`, arredondado e desempatado como no Dittobase. Ordem Ataque/Defesa/PS. As duas formas têm o mesmo resultado.

| Nível | 98% | 96% | 93% | 91% |
|---:|---|---|---|---|
| 40 (app) | 15/14/15 | 15/15/13 | 15/14/13 | 15/13/13 |
| 50 (padrão do Dittobase) | 15/14/15 | 15/13/15 | 15/12/15 | 15/11/15 |
| 51 | 15/14/15 | 15/13/15 | 15/12/15 | 15/11/15 |

A divergência com o Dittobase vem só do nível: a tabela do app segue o nível 40, padrão do Stadium sem preferências XL. Em 50, a combinação do app perde cerca de 0,26% (Ninetales) e 0,28% (Alola) de produto de atributos em 96/93/91%. A convenção 67%=10/10/10 permanece separada desse cálculo.
