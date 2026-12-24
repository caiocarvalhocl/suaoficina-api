package com.suaoficina.mail;

import com.suaoficina.user.User;
import com.suaoficina.workshop.WorkshopSettings;
import com.suaoficina.workshop.WorkshopSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Service
@org.springframework.context.annotation.DependsOn("mailConfigurationValidator")
@RequiredArgsConstructor
@Slf4j
public class PasswordEmailService {
    private final EmailSender sender;
    private final WorkshopSettingsRepository workshopRepository;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    public boolean temporaryPassword(User user, String password, long hours) {
        return send(user.getEmail(), "Senha temporária", frontendUrl + "/login", """
                Olá, %s!
                E-mail de acesso: %s
                Senha temporária: %s
                Validade: %d horas.
                Acesse %s/login e troque a senha no primeiro acesso. Não compartilhe sua senha.
                """.formatted(user.getName(), user.getEmail(), password, hours, frontendUrl));
    }

    public void resetPassword(User user, String token, long minutes) {
        send(user.getEmail(), "Redefinição de senha", frontendUrl + "/reset-password?token=" + token, """
                Para redefinir sua senha, acesse %s/reset-password?token=%s
                O link é válido por %d minutos. Se você não pediu, ignore este e-mail.
                """.formatted(frontendUrl, token, minutes));
    }

    private boolean send(String to, String type, String link, String body) {
        if (to == null || to.contains("\r") || to.contains("\n")) {
            return false;
        }
        try {
            String workshop = workshopRepository.findById(WorkshopSettings.ID)
                    .map(WorkshopSettings::getName).orElse("SuaOficina");
            String text = workshop + "\n" + body;
            String escapedLink = HtmlUtils.htmlEscape(link);
            String html = HtmlUtils.htmlEscape(text).replace("\n", "<br>")
                    .replace(escapedLink, "<a href=\"" + escapedLink + "\">Acessar</a>");
            sender.send(to, type, text, "<html><body><p>" + html + "</p></body></html>");
            return true;
        } catch (RuntimeException ex) {
            log.warn("Falha no envio de e-mail do tipo {}: falha de entrega", type);
            return false;
        }
    }
}
