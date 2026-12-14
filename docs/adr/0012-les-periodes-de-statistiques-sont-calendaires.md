# Les périodes de statistiques sont calendaires et courent jusqu'à aujourd'hui

Les statistiques se calculent sur une période calendaire qui va jusqu'à aujourd'hui : la semaine depuis lundi, le mois depuis le 1er, le trimestre civil (janvier–mars, avril–juin, juillet–septembre, octobre–décembre) et l'année scolaire depuis le 1er septembre. Un emprunt compte dans la période où il a commencé. Les bornes sont calculées en un seul endroit, `StatisticsPeriod.startOn`.

Rejetées : les fenêtres glissantes (7 jours, 30 jours, 365 jours), dont « l'année » chevaucherait deux années scolaires et fausserait la récompense des houses ; et les vrais trimestres scolaires, qui demandent une configuration propre à l'école.

## Consequences

Le début de l'année scolaire est fixé au 1er septembre tant que ses dates ne sont pas configurables (backlog, « Dates de l'année scolaire »). Ce jour-là, seul `StatisticsPeriod` change.
