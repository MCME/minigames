package com.mcmiddleearth.minigames.input;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Draws a {@link DialogView} as a Paper dialog. This is the ONLY class that imports Paper's dialog types. MockBukkit
 * cannot build dialogs, so it has no unit test: the in-game sheet covers it.
 * <p>
 * Every dialog is built anew per showing, with the after-action CLOSE (never WAIT_FOR_RESPONSE, whose waiting screen
 * the server cannot close) and Escape allowed. Every button is a custom click that works once within the view's
 * lifetime, and does nothing when the plugin has been disabled since (Paper keeps click callbacks) or when the clicker
 * is not a player. Callbacks run on the main thread. Text boxes hold at most 256 characters, and an initial value is
 * cut to fit.
 * <table>
 * <caption>View to dialog</caption>
 * <tr><td>Confirm</td><td>confirmation type, Yes and No buttons; both 60 s; Yes = button "yes", No and Escape =
 * cancelled</td></tr>
 * <tr><td>Choice, single</td><td>multi-action, one button per label (response button = the label's index), exit
 * button "Cancel" = cancelled; Escape also = cancelled; the error, if any, is the first body line, in red</td></tr>
 * <tr><td>Choice, multi</td><td>multi-action with one toggle per label (keys option_0, option_1, ...) and one
 * button "Submit" (button "submit"), exit button "Cancel"</td></tr>
 * <tr><td>Text</td><td>confirmation type, one text box keyed "answer", Submit (button "submit") and Cancel; the error
 * is the first body line, in red</td></tr>
 * <tr><td>Form</td><td>confirmation type, TEXT and NUMBER fields as text boxes, TOGGLE as a toggle; Save (button
 * "save") and Cancel; the error is the first body line, in red, then the body; the buttons answer for the form's
 * seconds plus an hour, so that {@link Forms} can tell a late click that the form expired</td></tr>
 * </table>
 * Values come back as text: a text box as typed, a toggle as "true" or "false".
 */
public final class PaperDialogPort implements DialogPort {

    private static final int MAX_TEXT = 256;
    private static final int BODY_WIDTH = 300;
    private static final int TEXT_WIDTH = 300;
    private static final int BUTTON_WIDTH = 150;
    private static final int CHOICE_BUTTON_WIDTH = 250;
    private static final Duration DEFAULT_LIFETIME = Duration.ofMinutes(5);
    private static final Duration CONFIRM_LIFETIME = Duration.ofSeconds(60);
    /** How long a form's buttons keep answering after the form's own lifetime, to say it has expired. */
    private static final Duration FORM_LATE_CLICKS = Duration.ofHours(1);

    private final Plugin plugin;

    public PaperDialogPort(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void show(Player p, DialogView view, Consumer<DialogResponse> onResponse) {
        p.showDialog(build(view, onResponse));
    }

    @Override
    public void close(Player p) {
        p.closeDialog();
    }

    private Dialog build(DialogView view, Consumer<DialogResponse> onResponse) {
        return switch (view) {
            case DialogView.Confirm c -> confirm(c, onResponse);
            case DialogView.Choice c -> choice(c, onResponse);
            case DialogView.Text t -> text(t, onResponse);
            case DialogView.Form f -> form(f, onResponse);
        };
    }

    private Dialog confirm(DialogView.Confirm view, Consumer<DialogResponse> onResponse) {
        ClickCallback.Options options = options(CONFIRM_LIFETIME);
        DialogBase base = base(view.title(), List.of(message(view.body())), List.of());
        ActionButton yes = button("Yes", BUTTON_WIDTH, plain(onResponse, new DialogResponse("yes", Map.of(), false), options));
        ActionButton no = button("No", BUTTON_WIDTH, plain(onResponse, DialogResponse.cancel(), options));
        return Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(yes, no)));
    }

    private Dialog choice(DialogView.Choice view, Consumer<DialogResponse> onResponse) {
        ClickCallback.Options options = options(lifetime(view.seconds()));
        ActionButton cancel = button("Cancel", BUTTON_WIDTH, plain(onResponse, DialogResponse.cancel(), options));
        List<Component> body = new ArrayList<>();
        if (view.error() != null) {
            body.add(Component.text(view.error(), NamedTextColor.RED));
        }
        if (view.body() != null && !view.body().isEmpty()) {
            body.add(message(view.body()));
        }
        if (!view.multi()) {
            List<ActionButton> buttons = new ArrayList<>();
            for (int i = 0; i < view.labels().size(); i++) {
                buttons.add(button(view.labels().get(i), CHOICE_BUTTON_WIDTH, plain(onResponse, new DialogResponse(String.valueOf(i), Map.of(), false), options)));
            }
            DialogBase base = base(view.title(), body, List.of());
            return Dialog.create(b -> b.empty().base(base)
                    .type(DialogType.multiAction(buttons).columns(1).exitAction(cancel).build()));
        }
        List<DialogInput> inputs = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < view.labels().size(); i++) {
            String key = "option_" + i;
            keys.add(key);
            inputs.add(DialogInput.bool(key, Component.text(view.labels().get(i))).build());
        }
        ActionButton submit = button("Submit", BUTTON_WIDTH, withValues(onResponse, "submit", keys, List.of(), options));
        DialogBase base = base(view.title(), body, inputs);
        return Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(List.of(submit)).columns(1).exitAction(cancel).build()));
    }

    private Dialog text(DialogView.Text view, Consumer<DialogResponse> onResponse) {
        ClickCallback.Options options = options(lifetime(view.seconds()));
        List<Component> body = new ArrayList<>();
        if (view.error() != null) {
            body.add(Component.text(view.error(), NamedTextColor.RED));
        }
        if (view.body() != null && !view.body().isEmpty()) {
            body.add(message(view.body()));
        }
        String hint = view.hint() == null || view.hint().isEmpty() ? " " : view.hint();
        DialogInput box = DialogInput.text("answer", Component.text(hint))
                .width(TEXT_WIDTH)
                .initial(fit(view.initial()))
                .maxLength(MAX_TEXT)
                .build();
        ActionButton submit = button("Submit", BUTTON_WIDTH, withValues(onResponse, "submit", List.of(), List.of("answer"), options));
        ActionButton cancel = button("Cancel", BUTTON_WIDTH, plain(onResponse, DialogResponse.cancel(), options));
        DialogBase base = base(view.title(), body, List.of(box));
        return Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(submit, cancel)));
    }

    private Dialog form(DialogView.Form view, Consumer<DialogResponse> onResponse) {
        // The buttons outlive the form, so that a late click reaches Forms and is told the form expired; Paper drops
        // an expired callback without a word.
        ClickCallback.Options options = options(lifetime(view.seconds()).plus(FORM_LATE_CLICKS));
        List<Component> body = new ArrayList<>();
        if (view.error() != null) {
            body.add(Component.text(view.error(), NamedTextColor.RED));
        }
        if (view.body() != null && !view.body().isEmpty()) {
            body.add(message(view.body()));
        }
        List<DialogInput> inputs = new ArrayList<>();
        List<String> toggles = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (DialogView.FormField field : view.fields()) {
            Component label = Component.text(field.label());
            if (field.kind() == DialogView.FormField.Kind.TOGGLE) {
                toggles.add(field.key());
                inputs.add(DialogInput.bool(field.key(), label).initial(Boolean.parseBoolean(field.initial())).build());
            } else {
                texts.add(field.key());
                int max = Math.min(MAX_TEXT, Math.max(1, field.maxLength()));
                String initial = field.initial() == null ? "" : field.initial();
                inputs.add(DialogInput.text(field.key(), label)
                        .width(TEXT_WIDTH)
                        .initial(initial.length() > max ? initial.substring(0, max) : initial)
                        .maxLength(max)
                        .build());
            }
        }
        ActionButton save = button("Save", BUTTON_WIDTH, withValues(onResponse, "save", toggles, texts, options));
        ActionButton cancel = button("Cancel", BUTTON_WIDTH, plain(onResponse, DialogResponse.cancel(), options));
        DialogBase base = base(view.title(), body, inputs);
        return Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(save, cancel)));
    }

    private static DialogBase base(String title, List<Component> body, List<DialogInput> inputs) {
        return DialogBase.builder(Component.text(title))
                .body(body.stream().map(line -> DialogBody.plainMessage(line, BODY_WIDTH)).toList())
                .inputs(inputs)
                .canCloseWithEscape(true)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .build();
    }

    private static Component message(String text) {
        return Component.text(text == null ? "" : text);
    }

    private static String fit(String initial) {
        if (initial == null) {
            return "";
        }
        return initial.length() > MAX_TEXT ? initial.substring(0, MAX_TEXT) : initial;
    }

    private static Duration lifetime(int seconds) {
        return seconds > 0 ? Duration.ofSeconds(seconds) : DEFAULT_LIFETIME;
    }

    private static ClickCallback.Options options(Duration lifetime) {
        return ClickCallback.Options.builder().uses(1).lifetime(lifetime).build();
    }

    private static ActionButton button(String label, int width, DialogAction action) {
        return ActionButton.builder(Component.text(label)).width(width).action(action).build();
    }

    /** A button that answers with a fixed response. */
    private DialogAction plain(Consumer<DialogResponse> onResponse, DialogResponse response,
                               ClickCallback.Options options) {
        return DialogAction.customClick((view, audience) -> deliver(audience, onResponse, response), options);
    }

    /** A button that reads the named toggles and text boxes from the submitted values. */
    private DialogAction withValues(Consumer<DialogResponse> onResponse, String buttonName, List<String> toggles,
                                    List<String> texts, ClickCallback.Options options) {
        return DialogAction.customClick((view, audience) -> {
            Map<String, String> values = new HashMap<>();
            for (String key : toggles) {
                Boolean on = view.getBoolean(key);
                values.put(key, String.valueOf(on != null && on));
            }
            for (String key : texts) {
                String typed = view.getText(key);
                values.put(key, typed == null ? "" : typed);
            }
            deliver(audience, onResponse, new DialogResponse(buttonName, values, false));
        }, options);
    }

    private void deliver(Audience audience, Consumer<DialogResponse> onResponse,
                         DialogResponse response) {
        if (plugin.isEnabled() && audience instanceof Player) {
            onResponse.accept(response);
        }
    }
}
