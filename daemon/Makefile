CC = gcc
CFLAGS = -O2 -Wall -Wextra -pthread

all: remote-daemon

remote-daemon: main.c
	$(CC) $(CFLAGS) -o remote-daemon main.c

clean:
	rm -f remote-daemon
