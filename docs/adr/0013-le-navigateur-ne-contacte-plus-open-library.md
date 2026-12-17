# Le navigateur ne contacte plus Open Library

Le serveur fait l'ISBN lookup auprès d'Open Library, renvoie au navigateur la fiche et l'aperçu de la couverture (en data URL), et enregistre lui-même la couverture Open Library une fois le livre créé (`POST /api/v1/covers/open-library`). Le navigateur ne contacte plus openlibrary.org ni covers.openlibrary.org. C'est ce qui permet au serveur de savoir d'où vient une couverture : il l'a prise lui-même.

Rejetés : le `<img>` qui chargeait l'aperçu depuis covers.openlibrary.org (deux appels pour une même image, et le navigateur resterait en contact avec Open Library) ; le renvoi par le navigateur des octets de la couverture Open Library (le serveur ne peut alors pas distinguer une couverture Open Library d'un fichier quelconque, et le mode démo ne peut pas refuser les fichiers sans refuser aussi Open Library).

## Consequences

`POST /api/v1/covers` ne reçoit plus que des fichiers choisis par l'utilisateur. L'adresse d'Open Library est une propriété (`booksnap.open-library.url`) : les tests la pointent vers une simulation, et un test de bout en bout ne simule jamais Open Library dans le navigateur, où `page.route` ne voit pas les appels du serveur.
