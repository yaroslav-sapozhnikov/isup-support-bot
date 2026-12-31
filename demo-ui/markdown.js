"use strict";

function renderMarkdown(container, text) {
    container.replaceChildren();
    const lines = String(text === null || text === undefined ? "" : text).split(/\r?\n/);
    let paragraph = [];
    let list = null;

    const appendInline = (element, value) => {
        const parts = value.split("**");
        for (let index = 0; index < parts.length; index += 1) {
            if (!parts[index]) {
                continue;
            }
            if (index % 2 === 1) {
                const strong = document.createElement("strong");
                strong.textContent = parts[index];
                element.append(strong);
            } else {
                element.append(document.createTextNode(parts[index]));
            }
        }
    };
    const flushParagraph = () => {
        if (paragraph.length === 0) {
            return;
        }
        const element = document.createElement("p");
        paragraph.forEach((line, index) => {
            if (index > 0) {
                element.append(document.createElement("br"));
            }
            appendInline(element, line);
        });
        container.append(element);
        paragraph = [];
    };
    const flushList = () => {
        if (list) {
            container.append(list.element);
            list = null;
        }
    };
    const appendListItem = (ordered, value) => {
        flushParagraph();
        if (!list || list.ordered !== ordered) {
            flushList();
            list = {ordered, element: document.createElement(ordered ? "ol" : "ul")};
        }
        const item = document.createElement("li");
        appendInline(item, value);
        list.element.append(item);
    };

    for (const line of lines) {
        const heading = line.match(/^(#{2,3})\s+(.+)$/);
        const ordered = line.match(/^\d+\.\s+(.+)$/);
        const unordered = line.match(/^[-*]\s+(.+)$/);
        if (heading) {
            flushParagraph();
            flushList();
            const element = document.createElement(heading[1].length === 2 ? "h2" : "h3");
            appendInline(element, heading[2]);
            container.append(element);
        } else if (ordered) {
            appendListItem(true, ordered[1]);
        } else if (unordered) {
            appendListItem(false, unordered[1]);
        } else if (!line.trim()) {
            flushParagraph();
            flushList();
        } else {
            flushList();
            paragraph.push(line);
        }
    }
    flushParagraph();
    flushList();
}
