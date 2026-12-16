---
name: order the app ${{ values.name }}
description: An App of 25 ordered through the Backstage template new-app, with its catalog Component.
---

**RU.** Заказ через портал (шаблон `new-app`, 27): App `${{ values.name }}` (образ `${{ values.image }}`, реплик
${{ values.replicas }}, база ${{ values.size }}) в `27-backstage/team` и его Component в `27-backstage/catalog-team`.
После merge Argo CD применяет App, Crossplane собирает базу и приложение, каталог портала показывает компонент.

**EN.** Ordered through the portal (template `new-app`, 27): App `${{ values.name }}` (image `${{ values.image }}`,
${{ values.replicas }} replicas, ${{ values.size }} database) in `27-backstage/team` and its Component in
`27-backstage/catalog-team`. After the merge Argo CD applies the App, Crossplane builds it, the portal shows it.
