package com.rentmate.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class UserPresenceServiceTest {

    @Test
    void detectsOnlinePresenceFromCacheAndRecentMongoTimestamp() {
        UserRepository userRepo = mock(UserRepository.class);
        UserDocument cachedUser = new UserDocument();
        cachedUser.setId("u-live");
        when(userRepo.findById("u-live")).thenReturn(Optional.of(cachedUser));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        UserPresenceService service = new UserPresenceService(userRepo);
        assertThat(service.isUserOnline("u-live")).isFalse();

        service.markActive("u-live");
        verify(userRepo).save(cachedUser);
        assertThat(cachedUser.getLastActiveAt()).isNotNull();
        assertThat(service.isUserOnline("u-live")).isTrue();

        UserDocument staleUser = new UserDocument();
        staleUser.setId("u-stale");
        staleUser.setLastActiveAt(Instant.now().minusSeconds(120));
        when(userRepo.findById("u-stale")).thenReturn(Optional.of(staleUser));
        assertThat(service.isUserOnline("u-stale")).isFalse();

        UserDocument recentMongoUser = new UserDocument();
        recentMongoUser.setId("u-recent");
        recentMongoUser.setLastActiveAt(Instant.now().minusSeconds(10));
        when(userRepo.findById("u-recent")).thenReturn(Optional.of(recentMongoUser));
        assertThat(service.isUserOnline("u-recent")).isTrue();
    }
}
