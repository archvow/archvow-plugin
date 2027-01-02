# 7. Overview

> 🇬🇧 [English version](/en/07-overview) · Version française

Overview est le premier onglet de la barre latérale : où en est le projet, son architecture, ses
contrôles, et les commandes qui portent sur tout le projet.

## Avant de lancer quoi que ce soit : le projet est-il prêt ?

`ArchvowProjectReadiness` (VS Code : `readiness()` dans `vscode/src/projectState.ts`) regarde le
disque seulement, sans lancer Python pour un projet qui n'est pas un projet archvow :

| État | Ce que montre le plugin |
|---|---|
| `NO_PROJECT` | « Ouvre un dossier » |
| `ROOT_MISSING` | le dossier du projet est introuvable |
| `NOT_INITIALIZED` | pas de `.archvow/project.vow` : **Initialiser Archvow** (l'assistant `init`, page [Les commandes](/09-commands)), comment adopter du code déjà là, et (0.25.0) **Pas encore sûr ? Regarde-le attraper une erreur** : `archvow try <exemple>` sur un exemple fini dans un dossier jetable, son résultat sous la carte, puis *Installer archvow dans ce dépôt* ou *Lire la spec de l'exemple* |
| `SPEC_INACCESSIBLE` | `project.vow` vide ou illisible |
| `READY` | l'espace de travail ; si la CLI échoue malgré tout, son message, avec Configurer Python et Réessayer |

## Le haut d'Overview (0.25.0)

De haut en bas, le même dans les deux IDE (VS Code : `overviewTab()` dans `vscode/media/workspace.js` ;
IntelliJ : `overviewPanel()`, les cartes d'`ArchvowOverviewCards`) : le conseil de branche, la carte des étapes
(**Commencer une fonctionnalité**, **Continuer <feature>**, **Tout est construit**) avec les commandes du projet dans
son **⋯**, les tests, **Contrôles**, **▶ Essayer en local…**, puis le pied. 0019 : la Vue d'ensemble ne porte jamais
de formulaire - ses boutons ouvrent un onglet d'éditeur ou lancent une commande ; rien d'utile au développeur n'est
parti, tout a bougé : Next / Check / Plus dans le ⋯, les liens d'Architecture dans une ligne sous Contrôles, Templates et la
version dans le pied, Langue et Rôle dans les paramètres.

Sur `main`, `master`, `develop` ou `development`, un conseil : créer une branche de fonctionnalité
(`ArchvowBranchAdvice`, `needsFeatureBranch()`). C'est un conseil, rien de plus : la politique de branches
appartient au dépôt et à la CI.

## Premiers pas (0.25.0, archvow 2.1)

Cinq étapes qu'archvow lit dans la spec, la vérification et Git (`workspace --json` « first_steps », contrat
2.1 ; `views/first_steps.py` côté archvow) : répondre aux fondations, ajouter une feature, ajouter son premier
composant et répondre à ses décisions, le construire puis Check, commiter. Le plugin ne calcule rien : il
affiche « N sur 5 faits », la première étape non faite avec son bouton (Spécifier, Ajouter une feature,
Ajouter un composant, Check ; aucun pour Commiter) et le lien « Essayer archvow sur un exemple d'abord »
(`archvow try`). La carte part quand les cinq sont faites : les exemples, finis, ne la montrent jamais.
Lecture : `firstSteps()` dans `vscode/src/overview.ts`, `ArchvowOverview.firstSteps` ; les deux lisent les
exemples à l'identique (`contract/overview/expected.json`, `OverviewRegression`).

## Le ⋯ de la carte des étapes (0019)

| Élément | Commande | Où va le résultat |
|---|---|---|
| Next | `next --json` (sa réponse entière : pas le bouton d'une étape) | l'onglet |
| Contrôle de livraison | `check --complete --json` | l'onglet ; et Check & Gates se met à jour |
| Doctor | `doctor --json` | l'onglet |
| Audit | `audit --json` | l'onglet |
| Briefs | le navigateur des briefs | l'onglet |
| Budget / Next | `next --base <Base> --json` | l'onglet |
| Diff, AI review | le formulaire de `diff` / `review`, `--base` déjà rempli | l'onglet |
| Tester archvow (--version) | `--version` | l'onglet |

Le **Vérifier** de l'étape Construire lance le `check --json` normal (ce qui bloque le commit) ; le contrôle de
livraison est dans le ⋯ (`cardMenu()` ; `ArchvowOverviewCards.withMenu`, `projectCommands` du panneau). ↻ (relire le
projet) est dans l'en-tête. Le **.vow du projet** n'a pas de
bouton (0.24.3) : il se lit par les commandes et les pages. La **Base** sert à Budget, Diff et Review :
la meilleure branche qui existe ici (`bestBase` : `develop` sur une branche de fonctionnalité Git flow, sinon
ce que nomme `origin/HEAD`, puis `origin/main`, `main`, `master`...), jusqu'à ce qu'une personne en
choisisse une dans la liste des branches et tags du dépôt (`git for-each-ref`, `refNames`). Une base qui
n'existe pas est refusée avant de lancer quoi que ce soit, avec les branches qui existent (`missingRef`,
`refProblem`).

## La carte Contrôles, le pied (0.25.0 ; 0019)

Plus de carte Architecture (0019) : les éléments d'un composant sont dans Composants, son état dans les étapes.
**Contrôles**, quand il y a quelque chose à corriger, donne les erreurs et avertissements, puis le **premier constat** : sa règle en mots (le
`title` de `check --json`), `ARCH005 · compute_vat.py:16`, et le bouton qui ouvre le fichier, nommé par ce
qu'il est (Ouvrir le code source, Ouvrir la vow, Afficher le dossier de configuration : `checkFileLabel`,
`ArchvowCheckActions.fileLabel`). Sans constat, une ligne : les totaux et « Voir les contrôles → ». Rien à corriger :
une ligne discrète, « ✓ Rien à corriger · Composants → » (`itemsLine()`, `ArchvowOverviewCards.itemsLine`), suivie des anciens liens de la carte Architecture : Prêts à construire, Éléments ouverts / faits / projet, Composants →.

**Le pied** : la chaîne de templates (elle ouvre Templates) et la version dite par archvow (en ton d'alerte quand elle
ne convient pas), puis la langue · le rôle · **Paramètres…** (`overviewFooter()` ; IntelliJ `overviewFooter`). Le rôle
est un paramètre : VS Code `archvow.role` (vide : choisi une fois par projet sur la Vue d'ensemble, gardé pour ce
projet), IntelliJ Settings → Tools → Archvow › Rôle.

## Les résultats

Un résultat n'est pas du JSON brut : `ArchvowResultFormatter` (VS Code : `renderResult()` dans
`vscode/src/formatter.ts`) le met en forme selon la commande : `check` (totaux, puis chaque
diagnostic), `audit`, `doctor` (à corriger, avertissements, ce qui va bien), `next`, `budget`,
`catalog`, et une forme générale pour le reste. Il n'affiche que les valeurs données par archvow,
jamais un texte `.vow` reconstruit. **Sortie brute** montre ce que la CLI a écrit, **Copier** le copie.

Pour une erreur connue (« No module named archvow », un exécutable introuvable, un accès refusé),
`advice()` ajoute en tête ce qu'il faut faire.

## L'architecture

Une ligne par composant : Composant, Type, Couche, Conteneur, **État**, **En attente**.
`ArchvowArchitectureView` (VS Code : le tableau `table.arch`). L'état vient de
`check --json` quand il le donne, sinon du `show` du composant ; il est traduit (`localizedState`).

Dans une barre latérale étroite, **Composant, État et En attente restent visibles** : Conteneur
disparaît d'abord, puis Couche, puis Type (l'infobulle de la ligne les donne tous) ; ensuite les noms
de composants sont coupés avec « … » ; seulement en dessous, le tableau défile sur le côté.
IntelliJ : `ArchvowArchitectureView.columnWidths` calcule les largeurs à partir du texte de chaque
colonne ; VS Code : des règles `@media` dans `vscode/media/workspace.css`.

Un double clic (IntelliJ) ou un clic (VS Code) ouvre le composant dans l'onglet.

## Check & Gates

`ArchvowChecksView` (VS Code : `checksView()`) : PASSED ou FAILED, les erreurs et avertissements, le
nombre par règle quand il y en a plusieurs (`counts` de `check --json`, « Par règle : ARCH012 1 ·
ARCH053 1 »), puis la liste des diagnostics, chaque ligne menée par sa règle en mots (le `title` d'archvow 2.1), puis
son code et sa gravité, puis le message (0.25.0). Le diagnostic choisi montre son message, son fichier,
et **l'explication de sa règle**, tirée de `contract/cli/rules.md` (`ArchvowRuleDocs`,
`ruleExplanation()`). Voir la règle ouvre la référence des contrôles ; Ouvrir le fichier va à la ligne.

## Briefs (0.16.0)

Un troisième sous-onglet à côté d'Architecture et de Check & Gates, depuis `brief show --json` d'archvow 1.20 (lu
avec l'architecture ; un archvow plus ancien n'a pas cette commande : l'onglet le dit). Chaque fichier de brief,
section par section : ✓ utilisée (les éléments qui en sont tirés), ○ pas encore utilisée avec **Rédiger avec
l'IA…** (le formulaire de draft-spec, la section remplie), ! changée depuis avec **Relire…** (ouvre la section) et
**Accepter le changement…** (le formulaire de `brief accept`). Son compte est les sections pas utilisées plus
celles qui ont changé ; Plus ▾ › Briefs l'ouvre. **Ajouter un dossier de briefs
(architecte)…** ouvre le formulaire d'init prérempli. VS Code : `briefsView()`, `briefsDue()` ; IntelliJ :
`ArchvowBriefs.statusHtml`, `ArchvowBriefs.due`, liens `DRAFT_LINK`, `ACCEPT_LINK`.

**Les fichiers d'une section (1.7.2, archvow 3.7.2)** : les images et PDF que chaque section lie (`files` de
`brief show`) s'affichent dessous - nom, type, « · changé » quand la section a changé depuis son acceptation,
« · absent » - et un clic offre Ouvrir et Retirer… (demandé d'abord, puis `brief detach`). **Ajouter un
fichier…** sur la ligne de chaque brief, sur le « Tiré de » du composant (sa section, sans choix :
`source.attachments` de `show <composant>`) et à côté du brief de la fonctionnalité (`brief_files` de `show
<fonctionnalité>`, avec un choix) ouvre une zone sur place : le fichier (Parcourir…), la section, où il est copié et
lié, la ligne sur les données personnelles, Ajouter (`brief attach`) / Annuler. VS Code : `fileChips()`,
`attachArea()`, `briefSections()`, le menu `attachment`, l'hôte `attachFile` / `detachFile` ; IntelliJ :
`ArchvowAttach` (ses liens `archvow-attach:` ; Retirer… demandé sur place), le panneau son `Host`.

**Sans brief, documents, formulaires (1.7.3, archvow 3.7.3)** : un composant ou une fonctionnalité sans brief a
« Pas encore de brief · Ajouter un fichier… » (la cible est son nom : `brief attach <composant|fonctionnalité>`) ; les
types `document` et `brief` (un .txt/.md, ligne « un brief : lié depuis … ») ; « Documents et images » dans les
formulaires d'ajout de composant et de fonctionnalité (VS Code `formFiles()`, l'hôte `attachAfterAdd` ; IntelliJ
`ArchvowFormFiles`, `addThenAttach`), l'étape « Adopter » (Code existant, `--file`), l'aide de Signature selon le type
(`ArchvowComponentTypes.signatureHint`) ; la page Briefs vide dit quoi écrire d'abord. Modifier la spec fait de
même (le type du composant, Documents et images ; des fichiers seuls lancent les lignes `brief attach`).

**Plus rapide avec archvow 3.7.4 (1.7.4)** : archvow garde ce que check a trouvé dans `.archvow/cache.local/` et le
réutilise ; les plugins ne changent rien - ils ne surveillent que `.archvow/**/*.vow`, donc les fichiers `.json` du
cache ne lancent jamais de rafraîchissement (un test dans chaque IDE le dit).

**Planifier d'abord (1.7.5, archvow 3.7.5)** : les premiers pas commencent par Planifier (`archvow brief plan`). Son
formulaire a un nom, une description et Le brief : ✦ Rédiger avec l'IA propose `# Nom`, la description et une section
`##` par fonctionnalité (texte seul) ; Écrire le brief envoie le texte avec `--stdin`. Puis Rédiger depuis un brief…
ouvre draft-spec dessus. VS Code : `planBrief()` dans `media/workspace.js` ; IntelliJ : `ArchvowPlanBox` (testé par
`PlanRegression`).

**La carte ne part plus (1.7.5 + 0016, archvow `in_progress`)** : `firstSteps(steps, in_progress)` (VS Code
`overview.ts`, IntelliJ `ArchvowOverview.firstSteps`) donne un `state` : `first` - Commencer une fonctionnalité, la
première, toutes ses étapes ; `next` - Continuer <feature>, une fonctionnalité suivante en cours, ses propres étapes
(composant, construire, commiter - trouvées par leur nom, `FEATURE_STEPS` : un projet sans fondation a cinq étapes) et
toute étape d'avant rouverte ; `built` - Tout est construit, avec Planifier puis Ajouter une fonctionnalité (0021 :
l'ordre des étapes). Sans
`in_progress` (un archvow plus ancien) la carte part quand tout est fait. `contract/overview/expected.json` garde l'état
de chaque exemple ; `OverviewRegression` dessine les trois.

**Tests et Essayer en local (0018, archvow 3.7.5 + 0009)** : `testRun(workspace.tests)` et `tryLocally(workspace.runs)`
(VS Code `overview.ts`, IntelliJ `ArchvowOverview`) lisent le dernier lancement local et les lignes de lancement ;
`attention` (un échec, un test marqué pas réussi, un lancement plus ancien que le code) décide de la carte Tests, sinon
seulement la ligne sous l'étape Construire et sur Tout est construit (`line`, `lineFr`). Lancer les tests lance la
commande `test_run` du template là où le développeur travaille : VS Code une tâche (`runInTerminal`, `ShellExecution`,
relecture sur `onDidEndTaskProcess`), IntelliJ la fenêtre Run (`ArchvowTestRun` : `GeneralCommandLine` par le shell,
`RunContentExecutor`, relecture à la fin) ; le dossier du Python du projet en tête du PATH. 0019 : la Vue d'ensemble a
un bouton **▶ Essayer en local…** ; le formulaire s'ouvre dans l'onglet d'éditeur (VS Code `tryView()`, IntelliJ
`ArchvowTryForm`) - général, pas propre à un template : le Point d'entrée (un pas prêt est listé, jamais choisi), la
Commande (le `base` d'archvow 0010 : la commande du template sans ses arguments, quand ils viennent en dernier), des
Paramètres libres (`arguments`), un Environnement libre (lignes NOM=valeur, gardées dans le SecretStorage de VS Code /
le PasswordSafe d'IntelliJ, jamais sur la ligne de commande) ; Lancer, Copier, Annuler ; les dernières valeurs gardées
par point d'entrée. `contract/overview/expected.json` garde les deux lectures de chaque
exemple ; `OverviewRegression` et `overview.test.ts` lisent le même lancement en échec.

**La case du Plan (0017)** : elle commence par `# <Nom>` et la description (VS Code `planStart()`, IntelliJ
`ArchvowPlanBox.start`, comme `plans.title_of` d'archvow) et les suit tant qu'on n'y tape pas ; seule une case changée
est envoyée (`--stdin`). Son ✦ est celui des réponses : VS Code `planCorner()` (le balisage et le menu de draftCorner),
IntelliJ `ArchvowDraftBox` avec un hôte du plan (`draftArguments`, `promptArguments`, `input`, `waiting`, `tipWith`,
`afterDraft` ; leurs valeurs par défaut sont celles des réponses). L'aperçu du formulaire prend la langue de la page
(`formPreview` envoie `fr`).

## Templates (1.0.0)

Une troisième ligne sous Architecture et Contrôles, depuis `templates` de `workspace --json` d'archvow 3.0 (lu avec
le reste, sans appel de plus) : la chaîne du projet, bases d'abord - « python-base ← pyspark-pipeline ←
acme-pyspark · 1 modifiés à la main ». **Voir les templates →** liste chaque template de `.archvow/templates/` :
sa version, sa description, ce qu'il étend (`extends`), d'où il vient (`archvow`, un dossier par son chemin depuis
la racine du projet, ou un paquet installé) et son état (ARCH060 quand sa copie a été modifiée à la main, avec
**Voir le changement** : `diff`). En haut, **Mettre à jour** (`template update`) et **Nouveau template**
(`template new`) ; en bas, les ajouts propres au projet (`.archvow/template/` : ses règles et ses agents) avec
**Ajouter une question** et **Ajouter une règle** (`template question` / `template rule`, `project` rempli).
Au-dessus de la vue d'ensemble, la ligne d'en-tête : `archvow 3.7.8 ✓ · ce plugin 1.7.8 fonctionne avec archvow
>=3.7.8,<4` (`compatLine()` ; IntelliJ : `compatHeader`), et, quand l'archvow installé est hors de l'intervalle, ce
qu'il faut faire (`compatCard()`). Les deux plugins font la même chose : VS Code `templatesSummary()` /
`templatesView()` dans `vscode/media/workspace.js` ; IntelliJ `ArchvowTemplates` (la ligne, la liste, ce qu'ouvre
chaque lien `archvow-template:`), testé par `TemplatesRegression`.

## La langue

En bas d'Overview : la langue de l'espace de travail (celle de l'IDE, anglais ou français). Elle est
là, et pas dans l'en-tête, pour que l'en-tête garde la place du nom du projet dans une fenêtre étroite.
