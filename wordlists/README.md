# Словари ParaWolf и источники данных

Файлы `ru.txt` и `en.txt` — текстовые списки, по одному слову на строку. Перед добавлением в ParaWolf данные нормализованы в верхний регистр; оставлены только буквенные слова длиной от 3 до 30 символов, дубликаты удалены.

## Русский словарь

Источник: [codemurt/russian-words](https://github.com/codemurt/russian-words), файл `russian.txt`.

В источнике указано более 137 000 слов, собранных на основе нескольких словарей. В ParaWolf оставлено 128 933 кириллических слова длиной 3–30 букв; буква Ё заменена на Е.

Лицензия источника: MIT. Copyright (c) 2023 codemurt.

Текст лицензии MIT:

> MIT License
>
> Copyright (c) 2023 codemurt
>
> Permission is hereby granted, free of charge, to any person obtaining a copy
> of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights
> to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is
> furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all
> copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
> SOFTWARE.

## Английский словарь

Источник: [david47k/top-english-wordlists](https://github.com/david47k/top-english-wordlists).

Объединены четыре списка по 100 000 позиций: общие слова, существительные, глаголы и прилагательные. Исходная коллекция основана на Google Books Ngrams (английский набор данных 20120701, 1950–2012). После фильтрации, объединения и удаления повторов в `en.txt` осталось 189 466 английских слов.

Лицензия исходных списков: Creative Commons Attribution 3.0 Unported (CC BY 3.0): https://creativecommons.org/licenses/by/3.0/

Атрибуция: David47k, *Top English Wordlists*, https://github.com/david47k/top-english-wordlists. Данные изменены: объединены четыре списка, оставлены только буквенные слова длиной 3–30 символов, дубликаты удалены, все слова переведены в верхний регистр.

## Ограничения

Ни один конечный словарь не содержит буквально все возможные слова: могут отсутствовать имена собственные, жаргон, новые слова, узкоспециальные термины и редкие формы. Автопоиск проверяет только прямые линии из 8 направлений и показывает слова, которые действительно присутствуют в сетке.
